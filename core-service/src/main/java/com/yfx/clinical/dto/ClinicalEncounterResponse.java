package com.yfx.clinical.dto;

import com.yfx.clinical.entity.ClinicalEncounter;

import java.time.LocalDateTime;

/**
 * 临床就诊记录响应数据传输对象。
 *
 * @param id 就诊记录主键 ID
 * @param patientId 患者 ID（脱敏场景下可为 null）
 * @param encounterNo 就诊业务流水号
 * @param encounterType 就诊类型（OUTPATIENT / INPATIENT / EMERGENCY / FOLLOWUP）
 * @param department 就诊科室
 * @param attendingDoctor 经治医生（脱敏场景下为 null）
 * @param visitAt 就诊/入院时间
 * @param dischargeAt 出院/离院时间
 * @param chiefComplaint 主诉
 * @param rawEventId 关联的原始事件 ID
 */
public record ClinicalEncounterResponse(
        Long id,
        Long patientId,
        String encounterNo,
        String encounterType,
        String department,
        String attendingDoctor,
        LocalDateTime visitAt,
        LocalDateTime dischargeAt,
        String chiefComplaint,
        Long rawEventId
) {

    /**
     * 将临床就诊实体转换为全量响应 DTO。
     *
     * @param encounter 就诊实体
     * @return 就诊响应 DTO
     */
    public static ClinicalEncounterResponse from(ClinicalEncounter encounter) {
        if (encounter == null) {
            return null;
        }
        return new ClinicalEncounterResponse(
                encounter.getId(),
                encounter.getPatientId(),
                encounter.getEncounterNo(),
                encounter.getEncounterType(),
                encounter.getDepartment(),
                encounter.getAttendingDoctor(),
                encounter.getVisitAt(),
                encounter.getDischargeAt(),
                encounter.getChiefComplaint(),
                encounter.getRawEventId()
        );
    }

    /**
     * 将临床就诊实体转换为脱敏后的就诊响应 DTO（抹除患者 ID 与医生姓名）。
     *
     * @param encounter 就诊实体
     * @return 脱敏后的就诊响应 DTO
     */
    public static ClinicalEncounterResponse deidentifiedFrom(ClinicalEncounter encounter) {
        if (encounter == null) {
            return null;
        }
        return new ClinicalEncounterResponse(
                encounter.getId(),
                null,
                encounter.getEncounterNo(),
                encounter.getEncounterType(),
                encounter.getDepartment(),
                null,
                encounter.getVisitAt(),
                encounter.getDischargeAt(),
                encounter.getChiefComplaint(),
                encounter.getRawEventId()
        );
    }
}
