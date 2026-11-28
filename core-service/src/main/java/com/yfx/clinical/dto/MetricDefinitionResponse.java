package com.yfx.clinical.dto;

import com.yfx.clinical.entity.MetricDefinition;

/**
 * 专病指标定义响应数据传输对象。
 *
 * @param id 指标 ID
 * @param diseaseId 关联疾病 ID
 * @param code 指标编码
 * @param name 指标名称
 * @param unit 测量单位
 * @param normalMin 正常范围下限
 * @param normalMax 正常范围上限
 * @param warnLow 低值预警阈值
 * @param warnHigh 高值预警阈值
 * @param criticalLow 低危急值
 * @param criticalHigh 高危急值
 * @param trendRuleJson 趋势规则配置 JSON
 */
public record MetricDefinitionResponse(
        Long id,
        Long diseaseId,
        String code,
        String name,
        String unit,
        Double normalMin,
        Double normalMax,
        Double warnLow,
        Double warnHigh,
        Double criticalLow,
        Double criticalHigh,
        String trendRuleJson
) {
    /**
     * 从专病指标定义实体转换为响应 DTO。
     *
     * @param entity 指标定义实体
     * @return 响应 DTO
     */
    public static MetricDefinitionResponse from(MetricDefinition entity) {
        if (entity == null) {
            return null;
        }
        return new MetricDefinitionResponse(
                entity.getId(),
                entity.getDiseaseId(),
                entity.getCode(),
                entity.getName(),
                entity.getUnit(),
                entity.getNormalMin(),
                entity.getNormalMax(),
                entity.getWarnLow(),
                entity.getWarnHigh(),
                entity.getCriticalLow(),
                entity.getCriticalHigh(),
                entity.getTrendRuleJson()
        );
    }
}
