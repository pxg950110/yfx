package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 创建临床数据源连接器请求参数。
 *
 * @param name 连接器唯一名称
 * @param sourceType 数据源类型（HIS_DB_VIEW/LIS_API/FHIR_R4/BATCH_FILE/SYNTHETIC_FACTORY）
 * @param endpointOrPath 访问端点 URL 或本地文件目录路径
 * @param configJson 扩展配置 JSON（如 JDBC 驱动、只读 SQL 查询语句或 API 认证信息）
 * @param cronExpr 定时调度 Cron 表达式（默认 0 *&#47;30 * * * *）
 * @param watermarkColumn 增量水位线字段名（默认 updated_at）
 * @param watermarkValue 初始增量水位线游标值
 * @param enabled 是否默认启用自动定时抽取（默认 true）
 */
public record CreateConnectorRequest(
        @NotBlank(message = "连接器名称不能为空")
        String name,

        @NotBlank(message = "数据源类型不能为空")
        String sourceType,

        @NotBlank(message = "访问端点或路径不能为空")
        String endpointOrPath,

        String configJson,
        String cronExpr,
        String watermarkColumn,
        String watermarkValue,
        Boolean enabled
) {
    /**
     * 便捷构造函数，填充默认值。
     *
     * @param name 连接器名称
     * @param sourceType 数据源类型
     * @param endpointOrPath 访问端点
     */
    public CreateConnectorRequest(String name, String sourceType, String endpointOrPath) {
        this(name, sourceType, endpointOrPath, "{}", "0 */30 * * * *", "updated_at", null, Boolean.TRUE);
    }
}
