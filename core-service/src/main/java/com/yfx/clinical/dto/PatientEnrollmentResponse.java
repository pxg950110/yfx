package com.yfx.clinical.dto;

import com.yfx.clinical.entity.PatientEnrollment;

import java.time.LocalDateTime;

/**
 * 患者专病入组响应数据传输对象。
 *
 * @param id 入组记录主键 ID
 * @param patientId 患者 ID
 * @param diseaseId 疾病模板 ID
 * @param doctorId 经治医生标识
 * @param customTargetsJson 个性化控制目标 JSON
 * @param screeningStatus 筛查入组状态（CANDIDATE/ACTIVE）
 * @param screeningReason 筛查命中原因
 * @param enrolledAt 入组时间
 */
public record PatientEnrollmentResponse(
        Long id,
        Long patientId,
        Long diseaseId,
        String doctorId,
        String customTargetsJson,
        String screeningStatus,
        String screeningReason,
        LocalDateTime enrolledAt
) {

    /**
     * 将专病入组实体转换为响应 DTO。
     *
     * @param enrollment 入组实体对象
     * @return 对应的入组响应 DTO
     */
    public static PatientEnrollmentResponse from(PatientEnrollment enrollment) {
        if (enrollment == null) {
            return null;
        }
        return new PatientEnrollmentResponse(
                enrollment.getId(),
                enrollment.getPatientId(),
                enrollment.getDiseaseId(),
                enrollment.getDoctorId(),
                enrollment.getCustomTargetsJson(),
                enrollment.getScreeningStatus(),
                enrollment.getScreeningReason(),
                enrollment.getEnrolledAt()
        );
    }
}
