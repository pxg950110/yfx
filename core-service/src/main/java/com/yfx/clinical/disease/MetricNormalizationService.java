package com.yfx.clinical.disease;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 临床指标编码映射与单位标准化服务。
 */
@Service
public class MetricNormalizationService {

    /**
     * 数值保留小数位数。
     */
    private static final int DECIMAL_SCALE = 3;

    /**
     * 标准化指标结果记录。
     *
     * @param standardMetricCode 标准指标编码
     * @param value 经过折算并保留精度的数值
     * @param unit 标准目标单位
     */
    public record NormalizedMetric(String standardMetricCode, double value, String unit) {}

    private final MetricCodeMappingRepository mappingRepository;

    /**
     * 构造指标标准化服务。
     *
     * @param mappingRepository 指标映射数据访问仓库
     */
    public MetricNormalizationService(MetricCodeMappingRepository mappingRepository) {
        this.mappingRepository = mappingRepository;
    }

    /**
     * 将外部系统上报的临床指标标准化为统一编码、目标单位及折算后数值。
     *
     * @param sourceSystem 来源系统标识（不可为空或空白）
     * @param externalCode 外部来源指标编码（不可为空或空白）
     * @param sourceUnit 来源单位（不可为空或空白）
     * @param rawValue 原始测量数值
     * @return 标准化指标结果
     * @throws IllegalArgumentException 当 sourceSystem、externalCode 或 sourceUnit 为空时抛出
     */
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

        return mappingRepository
                .findBySourceSystemAndExternalCodeAndSourceUnit(sourceSystem, externalCode, sourceUnit)
                .map(m -> {
                    BigDecimal factor = m.getConversionFactor() != null
                            ? BigDecimal.valueOf(m.getConversionFactor())
                            : BigDecimal.ONE;
                    double normalizedValue = BigDecimal.valueOf(rawValue)
                            .multiply(factor)
                            .setScale(DECIMAL_SCALE, RoundingMode.HALF_UP)
                            .doubleValue();
                    return new NormalizedMetric(m.getStandardMetricCode(), normalizedValue, m.getTargetUnit());
                })
                .orElseGet(() -> new NormalizedMetric(externalCode, rawValue, sourceUnit));
    }
}
