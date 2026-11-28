package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 专病指标定义实体。
 */
@Entity
@Table(name = "metric_definition", schema = "clinical")
public class MetricDefinition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;

    @Column(nullable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String unit;

    @Column(name = "normal_min")
    private Double normalMin;

    @Column(name = "normal_max")
    private Double normalMax;

    @Column(name = "warn_low")
    private Double warnLow;

    @Column(name = "warn_high")
    private Double warnHigh;

    @Column(name = "critical_low")
    private Double criticalLow;

    @Column(name = "critical_high")
    private Double criticalHigh;

    @Column(name = "trend_rule_json")
    private String trendRuleJson;

    /**
     * 默认构造方法。
     */
    public MetricDefinition() {
    }

    /**
     * 获取指标定义 ID。
     *
     * @return 指标 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置指标定义 ID。
     *
     * @param id 指标 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取所属疾病模板 ID。
     *
     * @return 疾病 ID
     */
    public Long getDiseaseId() {
        return diseaseId;
    }

    /**
     * 设置所属疾病模板 ID。
     *
     * @param diseaseId 疾病 ID
     */
    public void setDiseaseId(Long diseaseId) {
        this.diseaseId = diseaseId;
    }

    /**
     * 获取指标编码。
     *
     * @return 指标编码
     */
    public String getCode() {
        return code;
    }

    /**
     * 设置指标编码。
     *
     * @param code 指标编码
     */
    public void setCode(String code) {
        this.code = code;
    }

    /**
     * 获取指标名称。
     *
     * @return 指标名称
     */
    public String getName() {
        return name;
    }

    /**
     * 设置指标名称。
     *
     * @param name 指标名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取指标单位。
     *
     * @return 测量单位
     */
    public String getUnit() {
        return unit;
    }

    /**
     * 设置指标单位。
     *
     * @param unit 测量单位
     */
    public void setUnit(String unit) {
        this.unit = unit;
    }

    /**
     * 获取正常范围下限。
     *
     * @return 正常下限
     */
    public Double getNormalMin() {
        return normalMin;
    }

    /**
     * 设置正常范围下限。
     *
     * @param normalMin 正常下限
     */
    public void setNormalMin(Double normalMin) {
        this.normalMin = normalMin;
    }

    /**
     * 获取正常范围上限。
     *
     * @return 正常上限
     */
    public Double getNormalMax() {
        return normalMax;
    }

    /**
     * 设置正常范围上限。
     *
     * @param normalMax 正常上限
     */
    public void setNormalMax(Double normalMax) {
        this.normalMax = normalMax;
    }

    /**
     * 获取低值预警阈值。
     *
     * @return 低值预警值
     */
    public Double getWarnLow() {
        return warnLow;
    }

    /**
     * 设置低值预警阈值。
     *
     * @param warnLow 低值预警值
     */
    public void setWarnLow(Double warnLow) {
        this.warnLow = warnLow;
    }

    /**
     * 获取高值预警阈值。
     *
     * @return 高值预警值
     */
    public Double getWarnHigh() {
        return warnHigh;
    }

    /**
     * 设置高值预警阈值。
     *
     * @param warnHigh 高值预警值
     */
    public void setWarnHigh(Double warnHigh) {
        this.warnHigh = warnHigh;
    }

    /**
     * 获取低危急值。
     *
     * @return 低危急值
     */
    public Double getCriticalLow() {
        return criticalLow;
    }

    /**
     * 设置低危急值。
     *
     * @param criticalLow 低危急值
     */
    public void setCriticalLow(Double criticalLow) {
        this.criticalLow = criticalLow;
    }

    /**
     * 获取高危急值。
     *
     * @return 高危急值
     */
    public Double getCriticalHigh() {
        return criticalHigh;
    }

    /**
     * 设置高危急值。
     *
     * @param criticalHigh 高危急值
     */
    public void setCriticalHigh(Double criticalHigh) {
        this.criticalHigh = criticalHigh;
    }

    /**
     * 获取趋势规则配置 JSON。
     *
     * @return 趋势规则 JSON
     */
    public String getTrendRuleJson() {
        return trendRuleJson;
    }

    /**
     * 设置趋势规则配置 JSON。
     *
     * @param trendRuleJson 趋势规则 JSON
     */
    public void setTrendRuleJson(String trendRuleJson) {
        this.trendRuleJson = trendRuleJson;
    }
}
