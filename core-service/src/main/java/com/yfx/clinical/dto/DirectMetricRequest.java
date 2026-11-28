package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/**
 * 医生端直接录入专病指标请求参数。
 *
 * @param patientId 患者主键 ID
 * @param diseaseCode 专病模板编码（如 T2DM、HTN）
 * @param metricCode 临床指标编码（如 sbp、fasting_glucose）
 * @param value 指标数值
 * @param unit 指标工程单位（如 mmHg、mmol/L）
 * @param measuredAt 测量时间（为空时默认为当前时间）
 */
public record DirectMetricRequest(
        @NotNull(message = "患者ID不能为空")
        Long patientId,

        @NotBlank(message = "专病编码不能为空")
        String diseaseCode,

        @NotBlank(message = "指标编码不能为空")
        String metricCode,

        @NotNull(message = "指标数值不能为空")
        Double value,

        @NotBlank(message = "指标单位不能为空")
        String unit,

        LocalDateTime measuredAt
) {
}
