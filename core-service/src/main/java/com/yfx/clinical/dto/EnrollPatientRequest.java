package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 专病纳管入组请求参数。
 *
 * @param diseaseCode 疾病模板唯一编码（如 T2DM、HTN）
 * @param doctorId 经治医生标识
 * @param customTargetsJson 个性化控制目标 JSON
 */
public record EnrollPatientRequest(
        @NotBlank(message = "疾病编码不能为空")
        String diseaseCode,

        @NotBlank(message = "医生标识不能为空")
        String doctorId,

        String customTargetsJson
) {
}
