package com.yfx.clinical.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.yfx.clinical.entity.DataSourceConnector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 临床数据源连接器响应数据传输对象。
 *
 * @param id 连接器主键 ID
 * @param name 连接器唯一名称
 * @param sourceType 数据源类型（HIS_DB_VIEW/LIS_API/FHIR_R4/BATCH_FILE/SYNTHETIC_FACTORY）
 * @param endpointOrPath 访问端点 URL 或本地文件目录路径
 * @param configJson 扩展配置 JSON（敏感信息如密码已脱敏）
 * @param cronExpr 定时调度 Cron 表达式
 * @param watermarkColumn 增量水位线字段名
 * @param watermarkValue 当前增量水位线游标值
 * @param enabled 是否启用自动定时调度
 * @param status 连接器当前运行状态（IDLE/RUNNING/ERROR）
 * @param lastSyncAt 最近一次同步完成时间
 * @param totalIngested 累计接入记录总数
 * @param createdAt 创建时间
 */
public record DataSourceConnectorResponse(
        Long id,
        String name,
        String sourceType,
        String endpointOrPath,
        String configJson,
        String cronExpr,
        String watermarkColumn,
        String watermarkValue,
        Boolean enabled,
        String status,
        LocalDateTime lastSyncAt,
        Long totalIngested,
        LocalDateTime createdAt
) {

    private static final Logger log = LoggerFactory.getLogger(DataSourceConnectorResponse.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final String MASK = "******";
    private static final String REDACTED_PLACEHOLDER = "[INVALID_CONFIG_REDACTED]";
    private static final Set<String> SENSITIVE_KEYS = Set.of("password", "token", "authorization", "apikey", "secret");

    /**
     * 将连接器实体转换为响应 DTO，并自动对 configJson 中的敏感凭据进行脱敏。
     *
     * @param connector 连接器实体
     * @return 连接器响应 DTO
     */
    public static DataSourceConnectorResponse from(DataSourceConnector connector) {
        if (connector == null) {
            return null;
        }
        return new DataSourceConnectorResponse(
                connector.getId(),
                connector.getName(),
                connector.getSourceType(),
                connector.getEndpointOrPath(),
                maskConfigJson(connector.getConfigJson()),
                connector.getCronExpr(),
                connector.getWatermarkColumn(),
                connector.getWatermarkValue(),
                connector.getEnabled(),
                connector.getStatus(),
                connector.getLastSyncAt(),
                connector.getTotalIngested(),
                connector.getCreatedAt()
        );
    }

    private static String maskConfigJson(String rawJson) {
        if (rawJson == null || rawJson.isBlank() || "{}".equals(rawJson.trim())) {
            return rawJson;
        }
        try {
            JsonNode root = OBJECT_MAPPER.readTree(rawJson);
            if (root.isObject()) {
                maskObjectNode((ObjectNode) root);
                return OBJECT_MAPPER.writeValueAsString(root);
            }
            log.warn("configJson 不是合法 JSON Object 结构，执行安全遮盖");
            return REDACTED_PLACEHOLDER;
        } catch (Exception e) {
            log.warn("解析或脱敏 configJson 失败，采用安全遮盖防泄漏: {}", e.getMessage(), e);
            return REDACTED_PLACEHOLDER;
        }
    }

    private static void maskObjectNode(ObjectNode objectNode) {
        Iterator<Map.Entry<String, JsonNode>> fields = objectNode.fields();
        List<String> keysToMask = new ArrayList<>();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String key = entry.getKey();
            String lowerKey = key.toLowerCase().replace("-", "").replace("_", "");
            boolean isSensitive = false;
            for (String sens : SENSITIVE_KEYS) {
                if (lowerKey.contains(sens)) {
                    isSensitive = true;
                    break;
                }
            }
            if (isSensitive) {
                keysToMask.add(key);
            } else if (entry.getValue().isObject()) {
                maskObjectNode((ObjectNode) entry.getValue());
            }
        }
        for (String k : keysToMask) {
            objectNode.put(k, MASK);
        }
    }
}
