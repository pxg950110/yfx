package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 专病患者滑动时间窗口特征快照实体。
 */
@Entity
@Table(name = "disease_feature_snapshot", schema = "clinical")
public class DiseaseFeatureSnapshot {

    /**
     * 默认滑动窗口天数：30 天。
     */
    public static final int DEFAULT_WINDOW_DAYS = 30;

    /**
     * 风险等级：高风险。
     */
    public static final String RISK_HIGH = "HIGH";

    /**
     * 风险等级：中风险。
     */
    public static final String RISK_MEDIUM = "MEDIUM";

    /**
     * 风险等级：低风险。
     */
    public static final String RISK_LOW = "LOW";

    /**
     * 默认衍生特征标签 JSON 数组占位符。
     */
    public static final String DEFAULT_DERIVED_TAGS_JSON = "[]";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;

    @Column(name = "window_days", nullable = false)
    private Integer windowDays;

    @Column(name = "metrics_summary_json", nullable = false)
    private String metricsSummaryJson;

    @Column(name = "derived_tags_json", nullable = false)
    private String derivedTagsJson = DEFAULT_DERIVED_TAGS_JSON;

    @Column(name = "risk_level", nullable = false)
    private String riskLevel = RISK_LOW;

    @Column(name = "computed_at", nullable = false)
    private LocalDateTime computedAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public DiseaseFeatureSnapshot() {
    }

    /**
     * 获取特征快照主键 ID。
     *
     * @return 快照 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置特征快照主键 ID。
     *
     * @param id 快照 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取关联的患者主键 ID。
     *
     * @return 患者 ID
     */
    public Long getPatientId() {
        return patientId;
    }

    /**
     * 设置关联的患者主键 ID。
     *
     * @param patientId 患者 ID
     */
    public void setPatientId(Long patientId) {
        this.patientId = patientId;
    }

    /**
     * 获取关联的专病模板主键 ID。
     *
     * @return 专病模板 ID
     */
    public Long getDiseaseId() {
        return diseaseId;
    }

    /**
     * 设置关联的专病模板主键 ID。
     *
     * @param diseaseId 专病模板 ID
     */
    public void setDiseaseId(Long diseaseId) {
        this.diseaseId = diseaseId;
    }

    /**
     * 获取快照统计的滑动窗口天数。
     *
     * @return 滑动窗口天数
     */
    public Integer getWindowDays() {
        return windowDays;
    }

    /**
     * 设置快照统计的滑动窗口天数。
     *
     * @param windowDays 滑动窗口天数
     */
    public void setWindowDays(Integer windowDays) {
        this.windowDays = windowDays;
    }

    /**
     * 获取指标统计摘要 JSON（包含各指标均值、次数、最新值等）。
     *
     * @return 指标统计 JSON
     */
    public String getMetricsSummaryJson() {
        return metricsSummaryJson;
    }

    /**
     * 设置指标统计摘要 JSON。
     *
     * @param metricsSummaryJson 指标统计 JSON
     */
    public void setMetricsSummaryJson(String metricsSummaryJson) {
        this.metricsSummaryJson = metricsSummaryJson;
    }

    /**
     * 获取衍生临床特征标签列表 JSON。
     *
     * @return 衍生标签 JSON
     */
    public String getDerivedTagsJson() {
        return derivedTagsJson;
    }

    /**
     * 设置衍生临床特征标签列表 JSON。
     *
     * @param derivedTagsJson 衍生标签 JSON
     */
    public void setDerivedTagsJson(String derivedTagsJson) {
        this.derivedTagsJson = derivedTagsJson;
    }

    /**
     * 获取综合风险等级（HIGH / MEDIUM / LOW）。
     *
     * @return 风险等级
     */
    public String getRiskLevel() {
        return riskLevel;
    }

    /**
     * 设置综合风险等级。
     *
     * @param riskLevel 风险等级
     */
    public void setRiskLevel(String riskLevel) {
        this.riskLevel = riskLevel;
    }

    /**
     * 获取快照计算更新时间。
     *
     * @return 计算时间
     */
    public LocalDateTime getComputedAt() {
        return computedAt;
    }

    /**
     * 设置快照计算更新时间。
     *
     * @param computedAt 计算时间
     */
    public void setComputedAt(LocalDateTime computedAt) {
        this.computedAt = computedAt;
    }
}
