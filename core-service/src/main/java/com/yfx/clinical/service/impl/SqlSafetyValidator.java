package com.yfx.clinical.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 临床数据源 SQL 只读安全校验工具类。
 * 严格限制仅允许执行只读 SELECT 查询，坚决防御 SQL 注入、多语句批处理及 DML/DDL 越权破坏。
 */
public final class SqlSafetyValidator {

    private static final Logger log = LoggerFactory.getLogger(SqlSafetyValidator.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final Pattern SINGLE_LINE_COMMENT = Pattern.compile("--[^\r\n]*");
    private static final Pattern MULTI_LINE_COMMENT = Pattern.compile("/\\*[\\s\\S]*?\\*/");
    private static final Pattern FORBIDDEN_KEYWORDS = Pattern.compile(
            "(?i)\\b(INSERT|UPDATE|DELETE|DROP|ALTER|TRUNCATE|MERGE|CALL|EXEC)\\b"
    );

    private SqlSafetyValidator() {
    }

    /**
     * 校验 SQL 是否为纯只读单语句（SELECT 或 WITH ... SELECT）。
     * 若包含非法修改、结构变更关键字或多语句分号分隔，则抛出 IllegalArgumentException。
     *
     * @param sql 原始 SQL 语句
     * @throws IllegalArgumentException 当检测到非只读或危险 SQL 时抛出
     */
    public static void validateReadOnlySql(String sql) {
        if (sql == null || sql.isBlank()) {
            return;
        }

        // 1. 去除单行与多行注释
        String clean = SINGLE_LINE_COMMENT.matcher(sql).replaceAll(" ");
        clean = MULTI_LINE_COMMENT.matcher(clean).replaceAll(" ");

        // 2. 规范化空白字符
        String normalized = clean.replaceAll("\\s+", " ").trim();
        if (normalized.isEmpty()) {
            return;
        }

        // 3. 检查多语句（除末尾允许单个分号外，不允许其他分号分隔的多语句注入）
        if (normalized.contains(";")) {
            String withoutTrailingSemicolon = normalized.endsWith(";")
                    ? normalized.substring(0, normalized.length() - 1).trim()
                    : normalized;
            if (withoutTrailingSemicolon.contains(";")) {
                throw new IllegalArgumentException("禁止配置或执行包含多语句的 SQL 脚本: " + sql);
            }
        }

        // 4. 起始前缀必须为 SELECT 或 WITH
        String upper = normalized.toUpperCase();
        if (!upper.startsWith("SELECT ") && !upper.startsWith("WITH ") && !upper.equals("SELECT") && !upper.equals("WITH")) {
            throw new IllegalArgumentException("只允许执行 SELECT 或 WITH ... SELECT 只读查询语句: " + sql);
        }

        // 5. 校验禁用 DML/DDL 敏感关键字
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
