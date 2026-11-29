package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 临床数据源连接器实体，映射 clinical.data_source_connector 表。
 * 配置外部系统连接凭据、定时增量抽取表达式与水位线游标。
 */
@Entity
@Table(name = "data_source_connector", schema = "clinical")
public class DataSourceConnector {

    /**
     * HIS 数据库只读视图源类型。
     */
    public static final String TYPE_HIS_DB_VIEW = "HIS_DB_VIEW";

    /**
     * LIS REST 接口源类型。
     */
    public static final String TYPE_LIS_API = "LIS_API";

    /**
     * HL7 FHIR R4 标准源类型。
     */
    public static final String TYPE_FHIR_R4 = "FHIR_R4";

    /**
     * 批量文件接入源类型。
     */
    public static final String TYPE_BATCH_FILE = "BATCH_FILE";

    /**
     * 仿真数据工厂源类型。
     */
    public static final String TYPE_SYNTHETIC_FACTORY = "SYNTHETIC_FACTORY";

    /**
     * 闲置待机状态。
     */
    public static final String STATUS_IDLE = "IDLE";

    /**
     * 同步抽取运行中状态。
     */
    public static final String STATUS_RUNNING = "RUNNING";

    /**
     * 同步异常报错状态。
     */
    public static final String STATUS_ERROR = "ERROR";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, unique = true, length = 128)
    private String name;

    @Column(name = "source_type", nullable = false, length = 32)
    private String sourceType;

    @Column(name = "endpoint_or_path", nullable = false, length = 512)
    private String endpointOrPath;

    @Column(name = "config_json", nullable = false, columnDefinition = "TEXT")
    private String configJson = "{}";

    @Column(name = "cron_expr", nullable = false, length = 64)
    private String cronExpr = "0 */30 * * * *";

    @Column(name = "watermark_column", nullable = false, length = 64)
    private String watermarkColumn = "updated_at";

    @Column(name = "watermark_value", length = 64)
    private String watermarkValue;

    @Column(name = "enabled", nullable = false)
    private Boolean enabled = Boolean.TRUE;

    @Column(name = "status", nullable = false, length = 32)
    private String status = STATUS_IDLE;

    @Column(name = "last_sync_at")
    private LocalDateTime lastSyncAt;

    @Column(name = "total_ingested", nullable = false)
    private Long totalIngested = 0L;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public DataSourceConnector() {
    }

    /**
     * 获取连接器 ID。
     *
     * @return 连接器 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置连接器 ID。
     *
     * @param id 连接器 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取连接器名称。
     *
     * @return 连接器名称
     */
    public String getName() {
        return name;
    }

    /**
     * 设置连接器名称。
     *
     * @param name 连接器名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取数据源类型。
     *
     * @return 数据源类型
     */
    public String getSourceType() {
        return sourceType;
    }

    /**
     * 设置数据源类型。
     *
     * @param sourceType 数据源类型
     */
    public void setSourceType(String sourceType) {
        this.sourceType = sourceType;
    }

    /**
     * 获取访问端点 URL 或本地文件目录路径。
     *
     * @return 端点或路径
     */
    public String getEndpointOrPath() {
        return endpointOrPath;
    }

    /**
     * 设置访问端点 URL 或本地文件目录路径。
     *
     * @param endpointOrPath 端点或路径
     */
    public void setEndpointOrPath(String endpointOrPath) {
        this.endpointOrPath = endpointOrPath;
    }

    /**
     * 获取连接扩展配置 JSON。
     *
     * @return 配置 JSON
     */
    public String getConfigJson() {
        return configJson;
    }

    /**
     * 设置连接扩展配置 JSON。
     *
     * @param configJson 配置 JSON
     */
    public void setConfigJson(String configJson) {
        this.configJson = configJson;
    }

    /**
     * 获取定时调度 Cron 表达式。
     *
     * @return Cron 表达式
     */
    public String getCronExpr() {
        return cronExpr;
    }

    /**
     * 设置定时调度 Cron 表达式。
     *
     * @param cronExpr Cron 表达式
     */
    public void setCronExpr(String cronExpr) {
        this.cronExpr = cronExpr;
    }

    /**
     * 获取增量同步水位线判断字段名。
     *
     * @return 水位线字段名
     */
    public String getWatermarkColumn() {
        return watermarkColumn;
    }

    /**
     * 设置增量同步水位线判断字段名。
     *
     * @param watermarkColumn 水位线字段名
     */
    public void setWatermarkColumn(String watermarkColumn) {
        this.watermarkColumn = watermarkColumn;
    }

    /**
     * 获取当前增量同步水位线游标值。
     *
     * @return 水位线游标值
     */
    public String getWatermarkValue() {
        return watermarkValue;
    }

    /**
     * 设置当前增量同步水位线游标值。
     *
     * @param watermarkValue 水位线游标值
     */
    public void setWatermarkValue(String watermarkValue) {
        this.watermarkValue = watermarkValue;
    }

    /**
     * 获取是否启用自动定时调度。
     *
     * @return 是否启用
     */
    public Boolean getEnabled() {
        return enabled;
    }

    /**
     * 设置是否启用自动定时调度。
     *
     * @param enabled 是否启用
     */
    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * 获取连接器当前运行状态（IDLE/RUNNING/ERROR）。
     *
     * @return 状态
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设置连接器当前运行状态。
     *
     * @param status 状态
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 获取最近一次同步完成时间。
     *
     * @return 最近同步时间
     */
    public LocalDateTime getLastSyncAt() {
        return lastSyncAt;
    }

    /**
     * 设置最近一次同步完成时间。
     *
     * @param lastSyncAt 最近同步时间
     */
    public void setLastSyncAt(LocalDateTime lastSyncAt) {
        this.lastSyncAt = lastSyncAt;
    }

    /**
     * 获取历史累计接入记录总数。
     *
     * @return 累计记录数
     */
    public Long getTotalIngested() {
        return totalIngested;
    }

    /**
     * 设置历史累计接入记录总数。
     *
     * @param totalIngested 累计记录数
     */
    public void setTotalIngested(Long totalIngested) {
        this.totalIngested = totalIngested;
    }

    /**
     * 获取连接器创建时间。
     *
     * @return 创建时间
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * 设置连接器创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
