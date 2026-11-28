package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 患者专病入组与筛查候选实体。
 */
@Entity
@Table(name = "patient_enrollment", schema = "clinical")
public class PatientEnrollment {

    /**
     * 筛查状态：候选人（待医生确认）。
     */
    public static final String STATUS_CANDIDATE = "CANDIDATE";

    /**
     * 筛查状态：已入组（活跃纳管）。
     */
    public static final String STATUS_ACTIVE = "ACTIVE";

    /**
     * 默认个性化控制目标 JSON 占位符。
     */
    public static final String DEFAULT_CUSTOM_TARGETS_JSON = "{}";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;

    @Column(name = "doctor_id", nullable = false)
    private String doctorId;

    @Column(name = "custom_targets_json", nullable = false)
    private String customTargetsJson = DEFAULT_CUSTOM_TARGETS_JSON;

    @Column(name = "screening_status", nullable = false)
    private String screeningStatus = STATUS_ACTIVE;

    @Column(name = "screening_reason")
    private String screeningReason;

    @Column(name = "enrolled_at", nullable = false)
    private LocalDateTime enrolledAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public PatientEnrollment() {
    }

    /**
     * 获取入组记录主键 ID。
     *
     * @return 入组 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置入组记录主键 ID。
     *
     * @param id 入组 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取关联患者主键 ID。
     *
     * @return 患者 ID
     */
    public Long getPatientId() {
        return patientId;
    }

    /**
     * 设置关联患者主键 ID。
     *
     * @param patientId 患者 ID
     */
    public void setPatientId(Long patientId) {
        this.patientId = patientId;
    }

    /**
     * 获取关联疾病模板主键 ID。
     *
     * @return 疾病模板 ID
     */
    public Long getDiseaseId() {
        return diseaseId;
    }

    /**
     * 设置关联疾病模板主键 ID。
     *
     * @param diseaseId 疾病模板 ID
     */
    public void setDiseaseId(Long diseaseId) {
        this.diseaseId = diseaseId;
    }

    /**
     * 获取负责医生标识。
     *
     * @return 医生标识
     */
    public String getDoctorId() {
        return doctorId;
    }

    /**
     * 设置负责医生标识。
     *
     * @param doctorId 医生标识
     */
    public void setDoctorId(String doctorId) {
        this.doctorId = doctorId;
    }

    /**
     * 获取个性化控制目标配置 JSON。
     *
     * @return 个性化控制目标 JSON
     */
    public String getCustomTargetsJson() {
        return customTargetsJson;
    }

    /**
     * 设置个性化控制目标配置 JSON。
     *
     * @param customTargetsJson 个性化控制目标 JSON
     */
    public void setCustomTargetsJson(String customTargetsJson) {
        this.customTargetsJson = customTargetsJson;
    }

    /**
     * 获取入组筛查状态（CANDIDATE/ACTIVE 等）。
     *
     * @return 筛查入组状态
     */
    public String getScreeningStatus() {
        return screeningStatus;
    }

    /**
     * 设置入组筛查状态。
     *
     * @param screeningStatus 筛查入组状态
     */
    public void setScreeningStatus(String screeningStatus) {
        this.screeningStatus = screeningStatus;
    }

    /**
     * 获取筛查命中原因。
     *
     * @return 筛查命中原因
     */
    public String getScreeningReason() {
        return screeningReason;
    }

    /**
     * 设置筛查命中原因。
     *
     * @param screeningReason 筛查命中原因
     */
    public void setScreeningReason(String screeningReason) {
        this.screeningReason = screeningReason;
    }

    /**
     * 获取入组时间。
     *
     * @return 入组时间
     */
    public LocalDateTime getEnrolledAt() {
        return enrolledAt;
    }

    /**
     * 设置入组时间。
     *
     * @param enrolledAt 入组时间
     */
    public void setEnrolledAt(LocalDateTime enrolledAt) {
        this.enrolledAt = enrolledAt;
    }
}
