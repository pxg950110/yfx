package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 患者诊断记录实体，映射 clinical.patient_diagnosis 表。
 * 包含 ICD-10 诊断编码、诊断名称、主从分类及来源状态。
 */
@Entity
@Table(name = "patient_diagnosis", schema = "clinical")
public class PatientDiagnosis {

    /**
     * 默认主诊断类型。
     */
    public static final String TYPE_PRIMARY = "PRIMARY";

    /**
     * 合并症类型。
     */
    public static final String TYPE_COMORBIDITY = "COMORBIDITY";

    /**
     * 并发症类型。
     */
    public static final String TYPE_COMPLICATION = "COMPLICATION";

    /**
     * 临床医生确诊状态。
     */
    public static final String STATUS_CONFIRMED = "CONFIRMED";

    /**
     * AI 结构化抽取状态。
     */
    public static final String STATUS_AI_EXTRACTED = "AI_EXTRACTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "encounter_id")
    private Long encounterId;

    @Column(name = "icd10_code", nullable = false, length = 32)
    private String icd10Code;

    @Column(name = "disease_name", nullable = false, length = 128)
    private String diseaseName;

    @Column(name = "diagnosis_type", nullable = false, length = 32)
    private String diagnosisType = TYPE_PRIMARY;

    @Column(name = "diagnosed_at", nullable = false)
    private LocalDateTime diagnosedAt;

    @Column(name = "source_status", nullable = false, length = 32)
    private String sourceStatus = STATUS_CONFIRMED;

    @Column(name = "raw_event_id")
    private Long rawEventId;

    /**
     * 默认无参构造函数。
     */
    public PatientDiagnosis() {
    }

    /**
     * 获取诊断记录主键 ID。
     *
     * @return 诊断 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置诊断记录主键 ID。
     *
     * @param id 诊断 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取关联的患者主键 ID。
     *
     * @return 患者 ID
     */
    public Long getPatientId() {
        return patientId;
    }

    /**
     * 设置关联的患者主键 ID。
     *
     * @param patientId 患者 ID
     */
    public void setPatientId(Long patientId) {
        this.patientId = patientId;
    }

    /**
     * 获取关联的就诊记录 ID。
     *
     * @return 就诊记录 ID
     */
    public Long getEncounterId() {
        return encounterId;
    }

    /**
     * 设置关联的就诊记录 ID。
     *
     * @param encounterId 就诊记录 ID
     */
    public void setEncounterId(Long encounterId) {
        this.encounterId = encounterId;
    }

    /**
     * 获取标准 ICD-10 疾病编码。
     *
     * @return ICD-10 编码
     */
    public String getIcd10Code() {
        return icd10Code;
    }

    /**
     * 设置标准 ICD-10 疾病编码。
     *
     * @param icd10Code ICD-10 编码
     */
    public void setIcd10Code(String icd10Code) {
        this.icd10Code = icd10Code;
    }

    /**
     * 获取诊断疾病中文标准名称。
     *
     * @return 疾病名称
     */
    public String getDiseaseName() {
        return diseaseName;
    }

    /**
     * 设置诊断疾病中文标准名称。
     *
     * @param diseaseName 疾病名称
     */
    public void setDiseaseName(String diseaseName) {
        this.diseaseName = diseaseName;
    }

    /**
     * 获取诊断类型（PRIMARY/COMORBIDITY/COMPLICATION）。
     *
     * @return 诊断类型
     */
    public String getDiagnosisType() {
        return diagnosisType;
    }

    /**
     * 设置诊断类型。
     *
     * @param diagnosisType 诊断类型
     */
    public void setDiagnosisType(String diagnosisType) {
        this.diagnosisType = diagnosisType;
    }

    /**
     * 获取诊断确立时间。
     *
     * @return 诊断时间
     */
    public LocalDateTime getDiagnosedAt() {
        return diagnosedAt;
    }

    /**
     * 设置诊断确立时间。
     *
     * @param diagnosedAt 诊断时间
     */
    public void setDiagnosedAt(LocalDateTime diagnosedAt) {
        this.diagnosedAt = diagnosedAt;
    }

    /**
     * 获取诊断来源状态（CONFIRMED / AI_EXTRACTED）。
     *
     * @return 来源状态
     */
    public String getSourceStatus() {
        return sourceStatus;
    }

    /**
     * 设置诊断来源状态。
     *
     * @param sourceStatus 来源状态
     */
    public void setSourceStatus(String sourceStatus) {
        this.sourceStatus = sourceStatus;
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
