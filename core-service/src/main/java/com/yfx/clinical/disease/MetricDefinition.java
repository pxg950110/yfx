package com.yfx.clinical.disease;

import jakarta.persistence.*;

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

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getDiseaseId() { return diseaseId; }
    public void setDiseaseId(Long diseaseId) { this.diseaseId = diseaseId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public Double getNormalMin() { return normalMin; }
    public void setNormalMin(Double normalMin) { this.normalMin = normalMin; }
    public Double getNormalMax() { return normalMax; }
    public void setNormalMax(Double normalMax) { this.normalMax = normalMax; }
    public Double getWarnLow() { return warnLow; }
    public void setWarnLow(Double warnLow) { this.warnLow = warnLow; }
    public Double getWarnHigh() { return warnHigh; }
    public void setWarnHigh(Double warnHigh) { this.warnHigh = warnHigh; }
    public Double getCriticalLow() { return criticalLow; }
    public void setCriticalLow(Double criticalLow) { this.criticalLow = criticalLow; }
    public Double getCriticalHigh() { return criticalHigh; }
    public void setCriticalHigh(Double criticalHigh) { this.criticalHigh = criticalHigh; }
    public String getTrendRuleJson() { return trendRuleJson; }
    public void setTrendRuleJson(String trendRuleJson) { this.trendRuleJson = trendRuleJson; }
}
