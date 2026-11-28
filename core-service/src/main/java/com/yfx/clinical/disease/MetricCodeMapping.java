package com.yfx.clinical.disease;

import jakarta.persistence.*;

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

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSourceSystem() { return sourceSystem; }
    public void setSourceSystem(String sourceSystem) { this.sourceSystem = sourceSystem; }
    public String getExternalCode() { return externalCode; }
    public void setExternalCode(String externalCode) { this.externalCode = externalCode; }
    public String getExternalName() { return externalName; }
    public void setExternalName(String externalName) { this.externalName = externalName; }
    public String getStandardMetricCode() { return standardMetricCode; }
    public void setStandardMetricCode(String standardMetricCode) { this.standardMetricCode = standardMetricCode; }
    public String getSourceUnit() { return sourceUnit; }
    public void setSourceUnit(String sourceUnit) { this.sourceUnit = sourceUnit; }
    public String getTargetUnit() { return targetUnit; }
    public void setTargetUnit(String targetUnit) { this.targetUnit = targetUnit; }
    public Double getConversionFactor() { return conversionFactor; }
    public void setConversionFactor(Double conversionFactor) { this.conversionFactor = conversionFactor; }
}
