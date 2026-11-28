package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 内部网关将低置信度指标标记待人工审核请求数据传输对象。
 *
 * @param rawEventId 关联的原始事件主键 ID
 * @param patientId 患者主键 ID
 * @param diseaseCode 专病模板编码
 * @param proposedPayloadJson 推荐提取的结构化载荷 JSON
 * @param inferredTagsJson 提取标签列表 JSON
 * @param confidence 提取置信度（0.0 ~ 1.0）
 * @param evidenceExcerpt 提取依据原文摘录
 */
public record FlagEnrichmentRequest(
        Long rawEventId,

        @NotNull(message = "患者 ID 不能为空")
        Long patientId,

        @NotBlank(message = "专病编码不能为空")
        String diseaseCode,

        @NotBlank(message = "推荐载荷 JSON 不能为空")
        String proposedPayloadJson,

        String inferredTagsJson,

        @NotNull(message = "置信度不能为空")
        Double confidence,

        String evidenceExcerpt
) {
}
