package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 原始临床事件摄取请求参数。
 *
 * @param sourceSystem 数据源系统（如 HIS_LIS、EMR、HOME_DEVICE）
 * @param externalEventId 外部业务事件唯一 ID
 * @param patientRef 患者唯一编号或脱敏引用
 * @param eventType 业务事件类型（如 LAB、EMR、DEVICE）
 * @param payloadJson 原始结构化数据 JSON
 * @param rawText 原始非结构化自由文本
 */
public record RawEventRequest(
        @NotBlank(message = "数据源系统不能为空")
        String sourceSystem,

        @NotBlank(message = "外部事件ID不能为空")
        String externalEventId,

        @NotBlank(message = "患者标识不能为空")
        String patientRef,

        @NotBlank(message = "事件类型不能为空")
        String eventType,

        String payloadJson,

        String rawText
) {
}
