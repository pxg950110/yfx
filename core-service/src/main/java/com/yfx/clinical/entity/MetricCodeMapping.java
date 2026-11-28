package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 外部来源指标编码与标准指标映射实体。
 */
@Entity
@Table(name = "metric_code_mapping", schema = "clinical")
public class MetricCodeMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_system", nullable = false)
    private String sourceSystem;

    @Column(name = "external_code", nullable = false)
    private String externalCode;

    @Column(name = "external_name")
    private String externalName;

    @Column(name = "standard_metric_code", nullable = false)
    private String standardMetricCode;

    @Column(name = "source_unit", nullable = false)
    private String sourceUnit;

    @Column(name = "target_unit", nullable = false)
    private String targetUnit;

    @Column(name = "conversion_factor", nullable = false)
    private Double conversionFactor = 1.0;

    /**
     * 默认构造方法。
     */
    public MetricCodeMapping() {
    }

    /**
     * 获取映射 ID。
     *
     * @return 映射 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置映射 ID。
     *
     * @param id 映射 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取来源外部系统标识。
     *
     * @return 来源系统标识
     */
    public String getSourceSystem() {
        return sourceSystem;
    }

    /**
     * 设置来源外部系统标识。
     *
     * @param sourceSystem 来源系统标识
     */
    public void setSourceSystem(String sourceSystem) {
        this.sourceSystem = sourceSystem;
    }

    /**
     * 获取外部来源指标编码。
     *
     * @return 外部指标编码
     */
    public String getExternalCode() {
        return externalCode;
    }

    /**
     * 设置外部来源指标编码。
     *
     * @param externalCode 外部指标编码
     */
    public void setExternalCode(String externalCode) {
        this.externalCode = externalCode;
    }

    /**
     * 获取外部来源指标名称。
     *
     * @return 外部指标名称
     */
    public String getExternalName() {
        return externalName;
    }

    /**
     * 设置外部来源指标名称。
     *
     * @param externalName 外部指标名称
     */
    public void setExternalName(String externalName) {
        this.externalName = externalName;
    }

    /**
     * 获取平台标准化指标编码。
     *
     * @return 标准指标编码
     */
    public String getStandardMetricCode() {
        return standardMetricCode;
    }

    /**
     * 设置平台标准化指标编码。
     *
     * @param standardMetricCode 标准指标编码
     */
    public void setStandardMetricCode(String standardMetricCode) {
        this.standardMetricCode = standardMetricCode;
    }

    /**
     * 获取外部来源测量单位。
     *
     * @return 来源测量单位
     */
    public String getSourceUnit() {
        return sourceUnit;
    }

    /**
     * 设置外部来源测量单位。
     *
     * @param sourceUnit 来源测量单位
     */
    public void setSourceUnit(String sourceUnit) {
        this.sourceUnit = sourceUnit;
    }

    /**
     * 获取标准化目标测量单位。
     *
     * @return 目标测量单位
     */
    public String getTargetUnit() {
        return targetUnit;
    }

    /**
     * 设置标准化目标测量单位。
     *
     * @param targetUnit 目标测量单位
     */
    public void setTargetUnit(String targetUnit) {
        this.targetUnit = targetUnit;
    }

    /**
     * 获取数值转换折算乘数。
     *
     * @return 折算系数
     */
    public Double getConversionFactor() {
        return conversionFactor;
    }

    /**
     * 设置数值转换折算乘数。
     *
     * @param conversionFactor 折算系数
     */
    public void setConversionFactor(Double conversionFactor) {
        this.conversionFactor = conversionFactor;
    }
}
