package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/**
 * 内部网关提交富化指标请求数据传输对象。
 *
 * @param rawEventId 关联的原始事件主键 ID
 * @param patientId 患者主键 ID
 * @param diseaseCode 专病模板编码
 * @param sourceSystem 数据源系统标识
 * @param externalCode 外部指标原始编码
 * @param sourceUnit 原始工程单位
 * @param value 测量数值
 * @param measuredAt 测量发生时间
 * @param contextTagsJson 临床上下文标签 JSON
 */
public record CommitEnrichmentRequest(
        Long rawEventId,

        @NotNull(message = "患者 ID 不能为空")
        Long patientId,

        @NotBlank(message = "专病编码不能为空")
        String diseaseCode,

        String sourceSystem,

        String externalCode,

        String sourceUnit,

        @NotNull(message = "指标数值不能为空")
        Double value,

        LocalDateTime measuredAt,

        String contextTagsJson
) {
}
