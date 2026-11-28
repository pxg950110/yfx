package com.yfx.clinical.dto;

import java.util.List;

/**
 * 专病知识模板及关联指标定义复合响应数据传输对象。
 *
 * @param disease 专病知识模板详情
 * @param metrics 关联的指标定义列表
 */
public record DiseaseMetricsResponse(
        DiseaseTemplateResponse disease,
        List<MetricDefinitionResponse> metrics
) {
}
