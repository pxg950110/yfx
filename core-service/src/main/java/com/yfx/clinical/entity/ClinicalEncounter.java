package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 临床就诊记录实体，映射 clinical.clinical_encounter 表。
 * 覆盖门诊、住院、急诊及随访等全场景就诊信息，基于 (patientId, encounterNo) 保证唯一性。
 */
@Entity
@Table(name = "clinical_encounter", schema = "clinical")
public class ClinicalEncounter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "encounter_no", nullable = false, length = 64)
    private String encounterNo;

    @Column(name = "encounter_type", nullable = false, length = 32)
    private String encounterType;

    @Column(name = "department", nullable = false, length = 64)
    private String department;

    @Column(name = "attending_doctor", length = 64)
    private String attendingDoctor;

    @Column(name = "visit_at", nullable = false)
    private LocalDateTime visitAt;

    @Column(name = "discharge_at")
    private LocalDateTime dischargeAt;

    @Column(name = "chief_complaint", length = 512)
    private String chiefComplaint;

    @Column(name = "raw_event_id")
    private Long rawEventId;

    /**
     * 默认无参构造函数。
     */
    public ClinicalEncounter() {
    }

    /**
     * 获取就诊主键 ID。
     *
     * @return 就诊记录 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置就诊主键 ID。
     *
     * @param id 就诊记录 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取患者主键 ID。
     *
     * @return 患者 ID
     */
    public Long getPatientId() {
        return patientId;
    }

    /**
     * 设置患者主键 ID。
     *
     * @param patientId 患者 ID
     */
    public void setPatientId(Long patientId) {
        this.patientId = patientId;
    }

    /**
     * 获取就诊业务流水号。
     *
     * @return 就诊流水号
     */
    public String getEncounterNo() {
        return encounterNo;
    }

    /**
     * 设置就诊业务流水号。
     *
     * @param encounterNo 就诊流水号
     */
    public void setEncounterNo(String encounterNo) {
        this.encounterNo = encounterNo;
    }

    /**
     * 获取就诊类型（OUTPATIENT / INPATIENT / EMERGENCY / FOLLOWUP）。
     *
     * @return 就诊类型
     */
    public String getEncounterType() {
        return encounterType;
    }

    /**
     * 设置就诊类型。
     *
     * @param encounterType 就诊类型
     */
    public void setEncounterType(String encounterType) {
        this.encounterType = encounterType;
    }

    /**
     * 获取就诊科室。
     *
     * @return 科室名称
     */
    public String getDepartment() {
        return department;
    }

    /**
     * 设置就诊科室。
     *
     * @param department 科室名称
     */
    public void setDepartment(String department) {
        this.department = department;
    }

    /**
     * 获取经治/主管医生姓名。
     *
     * @return 经治医生姓名
     */
    public String getAttendingDoctor() {
        return attendingDoctor;
    }

    /**
     * 设置经治/主管医生姓名。
     *
     * @param attendingDoctor 经治医生姓名
     */
    public void setAttendingDoctor(String attendingDoctor) {
        this.attendingDoctor = attendingDoctor;
    }

    /**
     * 获取就诊开始或入院时间。
     *
     * @return 就诊时间
     */
    public LocalDateTime getVisitAt() {
        return visitAt;
    }

    /**
     * 设置就诊开始或入院时间。
     *
     * @param visitAt 就诊时间
     */
    public void setVisitAt(LocalDateTime visitAt) {
        this.visitAt = visitAt;
    }

    /**
     * 获取离院或出院时间。
     *
     * @return 出院时间
     */
    public LocalDateTime getDischargeAt() {
        return dischargeAt;
    }

    /**
     * 设置离院或出院时间。
     *
     * @param dischargeAt 出院时间
     */
    public void setDischargeAt(LocalDateTime dischargeAt) {
        this.dischargeAt = dischargeAt;
    }

    /**
     * 获取患者主诉。
     *
     * @return 主诉文本
     */
    public String getChiefComplaint() {
        return chiefComplaint;
    }

    /**
     * 设置患者主诉。
     *
     * @param chiefComplaint 主诉文本
     */
    public void setChiefComplaint(String chiefComplaint) {
        this.chiefComplaint = chiefComplaint;
    }

    /**
     * 获取关联的原始临床事件 ID。
     *
     * @return 原始事件 ID
     */
    public Long getRawEventId() {
        return rawEventId;
    }

    /**
     * 设置关联的原始临床事件 ID。
     *
     * @param rawEventId 原始事件 ID
     */
    public void setRawEventId(Long rawEventId) {
        this.rawEventId = rawEventId;
    }
}
