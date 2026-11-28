package com.yfx.clinical.service.impl;

import com.yfx.clinical.dto.NormalizedMetric;
import com.yfx.clinical.entity.MetricCodeMapping;
import com.yfx.clinical.repository.MetricCodeMappingRepository;
import com.yfx.clinical.service.MetricNormalizationService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * 临床指标编码映射与单位标准化服务实现。
 */
@Service
public class MetricNormalizationServiceImpl implements MetricNormalizationService {

    /**
     * 数值保留小数位数。
     */
    private static final int DECIMAL_SCALE = 3;

    private final MetricCodeMappingRepository mappingRepository;

    /**
     * 构造指标标准化服务实现。
     *
     * @param mappingRepository 指标映射数据访问仓库
     */
    public MetricNormalizationServiceImpl(MetricCodeMappingRepository mappingRepository) {
        this.mappingRepository = mappingRepository;
    }

    @Override
    public NormalizedMetric normalize(String sourceSystem, String externalCode, String sourceUnit, double rawValue) {
        if (sourceSystem == null || sourceSystem.isBlank()) {
            throw new IllegalArgumentException("sourceSystem 不能为空或空白");
        }
        if (externalCode == null || externalCode.isBlank()) {
            throw new IllegalArgumentException("externalCode 不能为空或空白");
        }
        if (sourceUnit == null || sourceUnit.isBlank()) {
            throw new IllegalArgumentException("sourceUnit 不能为空或空白");
        }

        Optional<MetricCodeMapping> mappingOptional = mappingRepository
                .findBySourceSystemAndExternalCodeAndSourceUnit(sourceSystem, externalCode, sourceUnit);

        if (mappingOptional.isPresent()) {
            MetricCodeMapping mapping = mappingOptional.get();
            BigDecimal factor = mapping.getConversionFactor() != null
                    ? BigDecimal.valueOf(mapping.getConversionFactor())
                    : BigDecimal.ONE;
            double normalizedValue = BigDecimal.valueOf(rawValue)
                    .multiply(factor)
                    .setScale(DECIMAL_SCALE, RoundingMode.HALF_UP)
                    .doubleValue();
            return new NormalizedMetric(mapping.getStandardMetricCode(), normalizedValue, mapping.getTargetUnit());
        }

        return new NormalizedMetric(externalCode, rawValue, sourceUnit);
    }
}
