package com.yfx.clinical.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 临床数据源 SQL 只读安全校验工具类。
 * 严格限制仅允许执行只读 SELECT 查询，坚决防御 SQL 注入、多语句批处理、注释篡改及 DML/DDL/系统函数越权破坏。
 */
public final class SqlSafetyValidator {

    private static final Logger log = LoggerFactory.getLogger(SqlSafetyValidator.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final Pattern SINGLE_LINE_COMMENT = Pattern.compile("--[^\r\n]*");
    private static final Pattern MULTI_LINE_COMMENT = Pattern.compile("/\\*[\\s\\S]*?\\*/");
    private static final Pattern STRING_LITERAL = Pattern.compile("'(?:[^']|'')*'");

    /**
     * 禁用关键字黑名单：DML/DDL 变更、PostgreSQL 读写滥用与系统管理函数。
     * 使用词边界匹配，先剥离字符串字面量与注释后再校验，避免误伤业务文本。
     */
    private static final Pattern FORBIDDEN_KEYWORDS = Pattern.compile(
            "(?i)\\b(INSERT|UPDATE|DELETE|DROP|ALTER|TRUNCATE|MERGE|CALL|EXEC"
                    + "|PG_SLEEP|PG_READ_FILE|PG_LS_DIR|PG_READ_BINARY_FILE|DBLINK|DBLINK_EXEC"
                    + "|COPY|LO_IMPORT|LO_EXPORT|LO_GET|PG_TERMINATE_BACKEND|PG_CREATE_RESTORE_POINT)\\b"
    );

    private SqlSafetyValidator() {
    }

    /**
     * 校验 SQL 是否为纯只读单语句（SELECT 或 WITH ... SELECT）。
     * 若包含非法修改、结构变更关键字、系统滥用函数、多语句分号分隔或注释篡改，则抛出 IllegalArgumentException。
     * 注意：字符串字面量与注释会在关键字校验前剥离，因此形如 'DROP TABLE x' 的业务文本不会被误判。
     *
     * @param sql 原始 SQL 语句
     * @throws IllegalArgumentException 当检测到非只读或危险 SQL 时抛出
     */
    public static void validateReadOnlySql(String sql) {
        if (sql == null || sql.isBlank()) {
            return;
        }

        // 1. 去除单行与多行注释（防注释篡改：剥离后不允许残留注释定界符）
        String clean = SINGLE_LINE_COMMENT.matcher(sql).replaceAll(" ");
        clean = MULTI_LINE_COMMENT.matcher(clean).replaceAll(" ");

        // 2. 剥离单引号字符串字面量（避免业务文本如 'DROP TABLE x' 误触发关键字黑名单）
        clean = STRING_LITERAL.matcher(clean).replaceAll(" ");

        // 3. 规范化空白字符
        String normalized = clean.replaceAll("\\s+", " ").trim();
        if (normalized.isEmpty()) {
            return;
        }

        // 4. 检查多语句（除末尾允许单个分号外，不允许其他分号分隔的多语句注入）
        if (normalized.contains(";")) {
            String withoutTrailingSemicolon = normalized.endsWith(";")
                    ? normalized.substring(0, normalized.length() - 1).trim()
                    : normalized;
            if (withoutTrailingSemicolon.contains(";")) {
                throw new IllegalArgumentException("禁止配置或执行包含多语句的 SQL 脚本: " + sql);
            }
        }

        // 5. 起始前缀必须为 SELECT 或 WITH
        String upper = normalized.toUpperCase();
        if (!upper.startsWith("SELECT ") && !upper.startsWith("WITH ") && !upper.equals("SELECT") && !upper.equals("WITH")) {
            throw new IllegalArgumentException("只允许执行 SELECT 或 WITH ... SELECT 只读查询语句: " + sql);
        }

        // 6. 注释剥离后校验原始语句中不残留任何注释定界符（防注释干扰绕过）
        if (sql.contains("/*") || sql.contains("*/")) {
            throw new IllegalArgumentException("禁止在 SQL 中使用块注释进行注释篡改: " + sql);
        }

        // 7. 校验禁用 DML/DDL/系统函数敏感关键字（基于已剥离字面量与注释的净文本）
        Matcher matcher = FORBIDDEN_KEYWORDS.matcher(normalized);
        if (matcher.find()) {
            throw new IllegalArgumentException("SQL 包含禁止的修改或系统管理关键字 [" + matcher.group() + "]: " + sql);
        }
    }

    /**
     * 从连接器配置或请求中提取 SQL 并执行安全校验。
     *
     * @param sourceType 数据源类型
     * @param endpointOrPath 端点或路径
     * @param configJson 扩展配置 JSON
     */
    public static void validateConnectorSql(String sourceType, String endpointOrPath, String configJson) {
        if (configJson != null && !configJson.isBlank()) {
            try {
                JsonNode root = OBJECT_MAPPER.readTree(configJson);
                if (root.hasNonNull("sql")) {
                    String sql = root.get("sql").asText();
                    validateReadOnlySql(sql);
                }
            } catch (IllegalArgumentException e) {
                throw e;
            } catch (Exception e) {
                log.warn("从 configJson 提取 sql 校验时发生异常: {}", e.getMessage(), e);
            }
        }

        if (endpointOrPath != null && !endpointOrPath.isBlank()) {
            String trimmed = endpointOrPath.trim();
            if (trimmed.regionMatches(true, 0, "SELECT", 0, 6)
                    || trimmed.regionMatches(true, 0, "WITH", 0, 4)
                    || trimmed.regionMatches(true, 0, "DELETE", 0, 6)
                    || trimmed.regionMatches(true, 0, "DROP", 0, 4)
                    || trimmed.regionMatches(true, 0, "UPDATE", 0, 6)
                    || trimmed.regionMatches(true, 0, "INSERT", 0, 6)) {
                validateReadOnlySql(trimmed);
            }
        }
    }
}
