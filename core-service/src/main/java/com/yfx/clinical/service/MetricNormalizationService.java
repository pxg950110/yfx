package com.yfx.clinical.service;

import com.yfx.clinical.dto.NormalizedMetric;

/**
 * 临床指标编码映射与单位标准化服务接口。
 */
public interface MetricNormalizationService {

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
    NormalizedMetric normalize(String sourceSystem, String externalCode, String sourceUnit, double rawValue);
}
