package com.yfx.clinical.dto;

/**
 * 标准化指标结果传输对象。
 *
 * @param standardMetricCode 标准指标编码
 * @param value 经过折算并保留精度的数值
 * @param unit 标准目标单位
 */
public record NormalizedMetric(
        String standardMetricCode,
        double value,
        String unit
) {
}
