package com.yfx.clinical.dto;

import com.yfx.clinical.entity.PatientProfile;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 患者档案响应数据传输对象。
 *
 * @param id 患者主键 ID
 * @param patientNo 院内唯一患者编号
 * @param patientPseudoId 虚拟脱敏患者标识
 * @param name 患者姓名
 * @param gender 性别
 * @param birthDate 出生日期
 * @param phoneMasked 脱敏手机号
 * @param baselineJson 基线指标 JSON
 * @param createdAt 档案创建时间
 */
public record PatientProfileResponse(
        Long id,
        String patientNo,
        String patientPseudoId,
        String name,
        String gender,
        LocalDate birthDate,
        String phoneMasked,
        String baselineJson,
        LocalDateTime createdAt
) {

    /**
     * 将患者实体对象转换为响应 DTO。
     *
     * @param profile 患者实体对象
     * @return 对应的患者响应 DTO
     */
    public static PatientProfileResponse from(PatientProfile profile) {
        if (profile == null) {
            return null;
        }
        return new PatientProfileResponse(
                profile.getId(),
                profile.getPatientNo(),
                profile.getPatientPseudoId(),
                profile.getName(),
                profile.getGender(),
                profile.getBirthDate(),
                profile.getPhoneMasked(),
                profile.getBaselineJson(),
                profile.getCreatedAt()
        );
    }
}
