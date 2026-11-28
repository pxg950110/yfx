package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * 创建患者档案请求参数。
 *
 * @param patientNo 院内唯一患者编号
 * @param name 患者真实姓名
 * @param gender 患者性别
 * @param birthDate 患者出生日期
 * @param phoneMasked 脱敏手机号
 * @param baselineJson 基线指标 JSON
 */
public record CreatePatientRequest(
        @NotBlank(message = "患者编号不能为空")
        String patientNo,

        @NotBlank(message = "患者姓名不能为空")
        String name,

        @NotBlank(message = "患者性别不能为空")
        String gender,

        @NotNull(message = "出生日期不能为空")
        LocalDate birthDate,

        String phoneMasked,

        String baselineJson
) {
}
