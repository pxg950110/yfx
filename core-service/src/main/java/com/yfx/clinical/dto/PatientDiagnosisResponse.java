package com.yfx.clinical.dto;

import com.yfx.clinical.entity.PatientDiagnosis;

import java.time.LocalDateTime;

/**
 * 患者诊断记录响应数据传输对象。
 *
 * @param id 诊断记录主键 ID
 * @param patientId 患者 ID
 * @param encounterId 关联就诊记录 ID
 * @param icd10Code ICD-10 诊断编码
 * @param diseaseName 诊断疾病名称
 * @param diagnosisType 诊断分类（PRIMARY/COMORBIDITY/COMPLICATION）
 * @param diagnosedAt 确诊时间
 * @param sourceStatus 诊断来源状态（CONFIRMED/AI_EXTRACTED）
 * @param rawEventId 关联的原始事件 ID
 */
public record PatientDiagnosisResponse(
        Long id,
        Long patientId,
        Long encounterId,
        String icd10Code,
        String diseaseName,
        String diagnosisType,
        LocalDateTime diagnosedAt,
        String sourceStatus,
        Long rawEventId
) {

    /**
     * 将诊断实体对象转换为响应 DTO。
     *
     * @param diagnosis 诊断实体
     * @return 诊断响应 DTO
     */
    public static PatientDiagnosisResponse from(PatientDiagnosis diagnosis) {
        if (diagnosis == null) {
            return null;
        }
        return new PatientDiagnosisResponse(
                diagnosis.getId(),
                diagnosis.getPatientId(),
                diagnosis.getEncounterId(),
                diagnosis.getIcd10Code(),
                diagnosis.getDiseaseName(),
                diagnosis.getDiagnosisType(),
                diagnosis.getDiagnosedAt(),
                diagnosis.getSourceStatus(),
                diagnosis.getRawEventId()
        );
    }

    /**
     * 将诊断实体对象转换为脱敏后的响应 DTO（抹除患者 ID）。
     *
     * @param diagnosis 诊断实体
     * @return 脱敏后的诊断响应 DTO
     */
    public static PatientDiagnosisResponse deidentifiedFrom(PatientDiagnosis diagnosis) {
        if (diagnosis == null) {
            return null;
        }
        return new PatientDiagnosisResponse(
                diagnosis.getId(),
                null,
                diagnosis.getEncounterId(),
                diagnosis.getIcd10Code(),
                diagnosis.getDiseaseName(),
                diagnosis.getDiagnosisType(),
                diagnosis.getDiagnosedAt(),
                diagnosis.getSourceStatus(),
                diagnosis.getRawEventId()
        );
    }
}
