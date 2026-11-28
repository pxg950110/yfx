package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 患者基础信息与基线特征实体。
 */
@Entity
@Table(name = "patient_profile", schema = "clinical")
public class PatientProfile {

    /**
     * 默认基线数据 JSON 占位符。
     */
    public static final String DEFAULT_BASELINE_JSON = "{}";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_no", nullable = false, unique = true)
    private String patientNo;

    @Column(name = "patient_pseudo_id", nullable = false, unique = true)
    private String patientPseudoId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String gender;

    @Column(name = "birth_date", nullable = false)
    private LocalDate birthDate;

    @Column(name = "phone_masked")
    private String phoneMasked;

    @Column(name = "baseline_json", nullable = false)
    private String baselineJson = DEFAULT_BASELINE_JSON;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public PatientProfile() {
    }

    /**
     * 获取患者主键 ID。
     *
     * @return 患者 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置患者主键 ID。
     *
     * @param id 患者 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取院内唯一患者编号。
     *
     * @return 患者编号
     */
    public String getPatientNo() {
        return patientNo;
    }

    /**
     * 设置院内唯一患者编号。
     *
     * @param patientNo 患者编号
     */
    public void setPatientNo(String patientNo) {
        this.patientNo = patientNo;
    }

    /**
     * 获取脱敏虚拟患者标识。
     *
     * @return 虚拟患者标识
     */
    public String getPatientPseudoId() {
        return patientPseudoId;
    }

    /**
     * 设置脱敏虚拟患者标识。
     *
     * @param patientPseudoId 虚拟患者标识
     */
    public void setPatientPseudoId(String patientPseudoId) {
        this.patientPseudoId = patientPseudoId;
    }

    /**
     * 获取患者真实姓名。
     *
     * @return 患者姓名
     */
    public String getName() {
        return name;
    }

    /**
     * 设置患者真实姓名。
     *
     * @param name 患者姓名
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取患者性别。
     *
     * @return 性别（M/F/O）
     */
    public String getGender() {
        return gender;
    }

    /**
     * 设置患者性别。
     *
     * @param gender 性别
     */
    public void setGender(String gender) {
        this.gender = gender;
    }

    /**
     * 获取患者出生日期。
     *
     * @return 出生日期
     */
    public LocalDate getBirthDate() {
        return birthDate;
    }

    /**
     * 设置患者出生日期。
     *
     * @param birthDate 出生日期
     */
    public void setBirthDate(LocalDate birthDate) {
        this.birthDate = birthDate;
    }

    /**
     * 获取掩码脱敏后的手机号码。
     *
     * @return 掩码手机号
     */
    public String getPhoneMasked() {
        return phoneMasked;
    }

    /**
     * 设置掩码脱敏后的手机号码。
     *
     * @param phoneMasked 掩码手机号
     */
    public void setPhoneMasked(String phoneMasked) {
        this.phoneMasked = phoneMasked;
    }

    /**
     * 获取患者基线指标及病史 JSON。
     *
     * @return 基线信息 JSON
     */
    public String getBaselineJson() {
        return baselineJson;
    }

    /**
     * 设置患者基线指标及病史 JSON。
     *
     * @param baselineJson 基线信息 JSON
     */
    public void setBaselineJson(String baselineJson) {
        this.baselineJson = baselineJson;
    }

    /**
     * 获取档案创建时间。
     *
     * @return 创建时间
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * 设置档案创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
