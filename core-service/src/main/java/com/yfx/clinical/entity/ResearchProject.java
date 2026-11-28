package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 临床科研项目实体。
 */
@Entity
@Table(name = "research_project", schema = "clinical")
public class ResearchProject {

    /**
     * 默认状态：活跃进行中。
     */
    public static final String STATUS_ACTIVE = "ACTIVE";

    /**
     * 默认入选标准 JSON 占位符。
     */
    public static final String DEFAULT_CRITERIA_JSON = "{}";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String title;

    @Column(name = "disease_code", nullable = false)
    private String diseaseCode;

    @Column(name = "pi_doctor_id", nullable = false)
    private String piDoctorId;

    @Column(name = "irb_approval_no", nullable = false)
    private String irbApprovalNo;

    @Column(name = "study_type", nullable = false)
    private String studyType;

    @Column(name = "criteria_json", nullable = false)
    private String criteriaJson = DEFAULT_CRITERIA_JSON;

    @Column(nullable = false)
    private String status = STATUS_ACTIVE;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public ResearchProject() {
    }

    /**
     * 获取科研项目主键 ID。
     *
     * @return 项目 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置科研项目主键 ID。
     *
     * @param id 项目 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取项目标题。
     *
     * @return 项目标题
     */
    public String getTitle() {
        return title;
    }

    /**
     * 设置项目标题。
     *
     * @param title 项目标题
     */
    public void setTitle(String title) {
        this.title = title;
    }

    /**
     * 获取关联专病编码。
     *
     * @return 专病编码
     */
    public String getDiseaseCode() {
        return diseaseCode;
    }

    /**
     * 设置关联专病编码。
     *
     * @param diseaseCode 专病编码
     */
    public void setDiseaseCode(String diseaseCode) {
        this.diseaseCode = diseaseCode;
    }

    /**
     * 获取主研医生 ID。
     *
     * @return 主研医生 ID
     */
    public String getPiDoctorId() {
        return piDoctorId;
    }

    /**
     * 设置主研医生 ID。
     *
     * @param piDoctorId 主研医生 ID
     */
    public void setPiDoctorId(String piDoctorId) {
        this.piDoctorId = piDoctorId;
    }

    /**
     * 获取伦理审查批件号。
     *
     * @return 伦理审查批件号
     */
    public String getIrbApprovalNo() {
        return irbApprovalNo;
    }

    /**
     * 设置伦理审查批件号。
     *
     * @param irbApprovalNo 伦理审查批件号
     */
    public void setIrbApprovalNo(String irbApprovalNo) {
        this.irbApprovalNo = irbApprovalNo;
    }

    /**
     * 获取研究类型。
     *
     * @return 研究类型
     */
    public String getStudyType() {
        return studyType;
    }

    /**
     * 设置研究类型。
     *
     * @param studyType 研究类型
     */
    public void setStudyType(String studyType) {
        this.studyType = studyType;
    }

    /**
     * 获取队列筛选标准 JSON 字符串。
     *
     * @return 筛选标准 JSON 字符串
     */
    public String getCriteriaJson() {
        return criteriaJson;
    }

    /**
     * 设置队列筛选标准 JSON 字符串。
     *
     * @param criteriaJson 筛选标准 JSON 字符串
     */
    public void setCriteriaJson(String criteriaJson) {
        this.criteriaJson = criteriaJson;
    }

    /**
     * 获取项目状态。
     *
     * @return 项目状态
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设置项目状态。
     *
     * @param status 项目状态
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 获取项目创建时间。
     *
     * @return 创建时间
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * 设置项目创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
