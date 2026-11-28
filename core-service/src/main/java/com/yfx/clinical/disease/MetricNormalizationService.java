package com.yfx.clinical.disease;

import org.springframework.stereotype.Service;

@Service
public class MetricNormalizationService {

    public record NormalizedMetric(String standardMetricCode, double value, String unit) {}

    private final MetricCodeMappingRepository mappingRepository;

    public MetricNormalizationService(MetricCodeMappingRepository mappingRepository) {
        this.mappingRepository = mappingRepository;
    }

    public NormalizedMetric normalize(String sourceSystem, String externalCode, String sourceUnit, double rawValue) {
        return mappingRepository
                .findBySourceSystemAndExternalCodeAndSourceUnit(sourceSystem, externalCode, sourceUnit)
                .map(m -> new NormalizedMetric(
                        m.getStandardMetricCode(),
                        Math.round(rawValue * m.getConversionFactor() * 1000.0) / 1000.0,
                        m.getTargetUnit()))
                .orElseGet(() -> new NormalizedMetric(externalCode, rawValue, sourceUnit));
    }
}
