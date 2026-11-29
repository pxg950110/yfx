package com.yfx.clinical.dto;

import com.yfx.clinical.entity.DataSourceConnector;

import java.time.LocalDateTime;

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

    /**
     * 将连接器实体转换为响应 DTO。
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
                connector.getConfigJson(),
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
}
