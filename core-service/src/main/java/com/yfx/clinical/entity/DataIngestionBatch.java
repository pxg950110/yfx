package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 数据接入治理批次台账实体，映射 clinical.data_ingestion_batch 表。
 * 记录批量导入、定时抽取与仿真生成的执行进度、质量得分与处理状态。
 */
@Entity
@Table(name = "data_ingestion_batch", schema = "clinical")
public class DataIngestionBatch {

    /**
     * 运行中状态。
     */
    public static final String STATUS_RUNNING = "RUNNING";

    /**
     * 全部完成状态。
     */
    public static final String STATUS_COMPLETED = "COMPLETED";

    /**
     * 部分成功状态。
     */
    public static final String STATUS_PARTIAL = "PARTIAL";

    /**
     * 失败状态。
     */
    public static final String STATUS_FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connector_id")
    private Long connectorId;

    @Column(name = "batch_no", nullable = false, unique = true, length = 64)
    private String batchNo;

    @Column(name = "source_format", nullable = false, length = 32)
    private String sourceFormat;

    @Column(name = "total_records", nullable = false)
    private Integer totalRecords = 0;

    @Column(name = "auto_committed", nullable = false)
    private Integer autoCommitted = 0;

    @Column(name = "flagged_review", nullable = false)
    private Integer flaggedReview = 0;

    @Column(name = "failed_records", nullable = false)
    private Integer failedRecords = 0;

    @Column(name = "quality_score", nullable = false)
    private Double qualityScore = 0.0;

    @Column(name = "status", nullable = false, length = 32)
    private String status = STATUS_COMPLETED;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    /**
     * 默认无参构造函数。
     */
    public DataIngestionBatch() {
    }

    /**
     * 获取批次 ID。
     *
     * @return 批次 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置批次 ID。
     *
     * @param id 批次 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取关联的连接器 ID。
     *
     * @return 连接器 ID
     */
    public Long getConnectorId() {
        return connectorId;
    }

    /**
     * 设置关联的连接器 ID。
     *
     * @param connectorId 连接器 ID
     */
    public void setConnectorId(Long connectorId) {
        this.connectorId = connectorId;
    }

    /**
     * 获取唯一批次流水号。
     *
     * @return 批次流水号
     */
    public String getBatchNo() {
        return batchNo;
    }

    /**
     * 设置唯一批次流水号。
     *
     * @param batchNo 批次流水号
     */
    public void setBatchNo(String batchNo) {
        this.batchNo = batchNo;
    }

    /**
     * 获取源数据格式（CSV/JSON/PDF/TXT/DB_PULL/API_PULL/SYNTHETIC）。
     *
     * @return 源数据格式
     */
    public String getSourceFormat() {
        return sourceFormat;
    }

    /**
     * 设置源数据格式。
     *
     * @param sourceFormat 源数据格式
     */
    public void setSourceFormat(String sourceFormat) {
        this.sourceFormat = sourceFormat;
    }

    /**
     * 获取批次记录总数。
     *
     * @return 记录总数
     */
    public Integer getTotalRecords() {
        return totalRecords;
    }

    /**
     * 设置批次记录总数。
     *
     * @param totalRecords 记录总数
     */
    public void setTotalRecords(Integer totalRecords) {
        this.totalRecords = totalRecords;
    }

    /**
     * 获取自动原子提交落库数。
     *
     * @return 自动落库数
     */
    public Integer getAutoCommitted() {
        return autoCommitted;
    }

    /**
     * 设置自动原子提交落库数。
     *
     * @param autoCommitted 自动落库数
     */
    public void setAutoCommitted(Integer autoCommitted) {
        this.autoCommitted = autoCommitted;
    }

    /**
     * 获取转入人工审核队列记录数。
     *
     * @return 转人工审核数
     */
    public Integer getFlaggedReview() {
        return flaggedReview;
    }

    /**
     * 设置转入人工审核队列记录数。
     *
     * @param flaggedReview 转人工审核数
     */
    public void setFlaggedReview(Integer flaggedReview) {
        this.flaggedReview = flaggedReview;
    }

    /**
     * 获取接入失败记录数。
     *
     * @return 失败数
     */
    public Integer getFailedRecords() {
        return failedRecords;
    }

    /**
     * 设置接入失败记录数。
     *
     * @param failedRecords 失败数
     */
    public void setFailedRecords(Integer failedRecords) {
        this.failedRecords = failedRecords;
    }

    /**
     * 获取批次数据质量得分（0.0 ~ 100.0）。
     *
     * @return 质量得分
     */
    public Double getQualityScore() {
        return qualityScore;
    }

    /**
     * 设置批次数据质量得分。
     *
     * @param qualityScore 质量得分
     */
    public void setQualityScore(Double qualityScore) {
        this.qualityScore = qualityScore;
    }

    /**
     * 获取批次处理状态（RUNNING/COMPLETED/PARTIAL/FAILED）。
     *
     * @return 状态
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设置批次处理状态。
     *
     * @param status 状态
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 获取异常错误信息。
     *
     * @return 错误信息
     */
    public String getErrorMessage() {
        return errorMessage;
    }

    /**
     * 设置异常错误信息。
     *
     * @param errorMessage 错误信息
     */
    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    /**
     * 获取批次开始创建时间。
     *
     * @return 创建时间
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * 设置批次开始创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * 获取批次执行结束时间。
     *
     * @return 结束时间
     */
    public LocalDateTime getFinishedAt() {
        return finishedAt;
    }

    /**
     * 设置批次执行结束时间。
     *
     * @param finishedAt 结束时间
     */
    public void setFinishedAt(LocalDateTime finishedAt) {
        this.finishedAt = finishedAt;
    }
}
