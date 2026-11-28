package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 专病标准临床指标记录实体。
 */
@Entity
@Table(name = "metric_record", schema = "clinical")
public class MetricRecord {

    /**
     * 默认上下文标签 JSON 占位符。
     */
    public static final String DEFAULT_CONTEXT_TAGS_JSON = "{}";

    /**
     * 默认处理管道标识：规则引擎。
     */
    public static final String DEFAULT_PROCESSED_BY = "RULE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;

    @Column(name = "raw_event_id")
    private Long rawEventId;

    @Column(name = "metric_code", nullable = false)
    private String metricCode;

    @Column(name = "value_num", nullable = false)
    private Double valueNum;

    @Column(nullable = false)
    private String unit;

    @Column(name = "context_tags_json", nullable = false)
    private String contextTagsJson = DEFAULT_CONTEXT_TAGS_JSON;

    @Column(name = "measured_at", nullable = false)
    private LocalDateTime measuredAt;

    @Column(nullable = false)
    private String source;

    @Column(name = "processed_by", nullable = false)
    private String processedBy = DEFAULT_PROCESSED_BY;

    @Column(name = "dedup_key", nullable = false, unique = true)
    private String dedupKey;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public MetricRecord() {
    }

    /**
     * 获取指标记录 ID。
     *
     * @return 指标记录 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置指标记录 ID。
     *
     * @param id 指标记录 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取关联的患者主键 ID。
     *
     * @return 患者主键 ID
     */
    public Long getPatientId() {
        return patientId;
    }

    /**
     * 设置关联的患者主键 ID。
     *
     * @param patientId 患者主键 ID
     */
    public void setPatientId(Long patientId) {
        this.patientId = patientId;
    }

    /**
     * 获取关联的专病模板主键 ID。
     *
     * @return 专病模板主键 ID
     */
    public Long getDiseaseId() {
        return diseaseId;
    }

    /**
     * 设置关联的专病模板主键 ID。
     *
     * @param diseaseId 专病模板主键 ID
     */
    public void setDiseaseId(Long diseaseId) {
        this.diseaseId = diseaseId;
    }

    /**
     * 获取源原始事件 ID（可为空）。
     *
     * @return 原始事件 ID
     */
    public Long getRawEventId() {
        return rawEventId;
    }

    /**
     * 设置源原始事件 ID。
     *
     * @param rawEventId 原始事件 ID
     */
    public void setRawEventId(Long rawEventId) {
        this.rawEventId = rawEventId;
    }

    /**
     * 获取标准指标编码（如 fasting_glucose、sbp）。
     *
     * @return 标准指标编码
     */
    public String getMetricCode() {
        return metricCode;
    }

    /**
     * 设置标准指标编码。
     *
     * @param metricCode 标准指标编码
     */
    public void setMetricCode(String metricCode) {
        this.metricCode = metricCode;
    }

    /**
     * 获取归一化数值。
     *
     * @return 归一化数值
     */
    public Double getValueNum() {
        return valueNum;
    }

    /**
     * 设置归一化数值。
     *
     * @param valueNum 归一化数值
     */
    public void setValueNum(Double valueNum) {
        this.valueNum = valueNum;
    }

    /**
     * 获取标准工程单位。
     *
     * @return 标准单位
     */
    public String getUnit() {
        return unit;
    }

    /**
     * 设置标准工程单位。
     *
     * @param unit 标准单位
     */
    public void setUnit(String unit) {
        this.unit = unit;
    }

    /**
     * 获取上下文标签 JSON（如空腹、餐后、服药后）。
     *
     * @return 上下文标签 JSON
     */
    public String getContextTagsJson() {
        return contextTagsJson;
    }

    /**
     * 设置上下文标签 JSON。
     *
     * @param contextTagsJson 上下文标签 JSON
     */
    public void setContextTagsJson(String contextTagsJson) {
        this.contextTagsJson = contextTagsJson;
    }

    /**
     * 获取实际测量/采集时间。
     *
     * @return 测量时间
     */
    public LocalDateTime getMeasuredAt() {
        return measuredAt;
    }

    /**
     * 设置实际测量/采集时间。
     *
     * @param measuredAt 测量时间
     */
    public void setMeasuredAt(LocalDateTime measuredAt) {
        this.measuredAt = measuredAt;
    }

    /**
     * 获取数据来源说明（HIS_SYNC / CLINICAL_UI / MANUAL / REVIEW_CONFIRMED 等）。
     *
     * @return 数据来源
     */
    public String getSource() {
        return source;
    }

    /**
     * 设置数据来源说明。
     *
     * @param source 数据来源
     */
    public void setSource(String source) {
        this.source = source;
    }

    /**
     * 获取处理者类型（RULE / AGENT / DOCTOR）。
     *
     * @return 处理者类型
     */
    public String getProcessedBy() {
        return processedBy;
    }

    /**
     * 设置处理者类型。
     *
     * @param processedBy 处理者类型
     */
    public void setProcessedBy(String processedBy) {
        this.processedBy = processedBy;
    }

    /**
     * 获取去重唯一业务键。
     *
     * @return 去重键
     */
    public String getDedupKey() {
        return dedupKey;
    }

    /**
     * 设置去重唯一业务键。
     *
     * @param dedupKey 去重键
     */
    public void setDedupKey(String dedupKey) {
        this.dedupKey = dedupKey;
    }

    /**
     * 获取记录创建时间。
     *
     * @return 创建时间
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * 设置记录创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
