package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 专病临床干预建议草稿实体。
 */
@Entity
@Table(name = "intervention_draft", schema = "clinical")
public class InterventionDraft {

    /**
     * 草稿状态：待审核草稿。
     */
    public static final String STATUS_DRAFT = "DRAFT";

    /**
     * 草稿状态：已审核通过。
     */
    public static final String STATUS_APPROVED = "APPROVED";

    /**
     * 草稿状态：已拒绝。
     */
    public static final String STATUS_REJECTED = "REJECTED";

    /**
     * 默认引文/循证依据 JSON 数组。
     */
    public static final String DEFAULT_CITATIONS_JSON = "[]";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;

    @Column(name = "source_run_id")
    private String sourceRunId;

    @Column(name = "draft_type", nullable = false)
    private String draftType;

    @Column(name = "content_json", nullable = false)
    private String contentJson;

    @Column(name = "citations_json", nullable = false)
    private String citationsJson = DEFAULT_CITATIONS_JSON;

    @Column(nullable = false)
    private String status = STATUS_DRAFT;

    @Column(name = "reviewed_by")
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public InterventionDraft() {
    }

    /**
     * 获取草稿主键 ID。
     *
     * @return 草稿 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置草稿主键 ID。
     *
     * @param id 草稿 ID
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
     * 获取专病模板主键 ID。
     *
     * @return 专病模板 ID
     */
    public Long getDiseaseId() {
        return diseaseId;
    }

    /**
     * 设置专病模板主键 ID。
     *
     * @param diseaseId 专病模板 ID
     */
    public void setDiseaseId(Long diseaseId) {
        this.diseaseId = diseaseId;
    }

    /**
     * 获取生成草稿的 AI 运行批次标识。
     *
     * @return 批次标识
     */
    public String getSourceRunId() {
        return sourceRunId;
    }

    /**
     * 设置生成草稿的 AI 运行批次标识。
     *
     * @param sourceRunId 批次标识
     */
    public void setSourceRunId(String sourceRunId) {
        this.sourceRunId = sourceRunId;
    }

    /**
     * 获取干预草稿业务类型。
     *
     * @return 草稿类型
     */
    public String getDraftType() {
        return draftType;
    }

    /**
     * 设置干预草稿业务类型。
     *
     * @param draftType 草稿类型
     */
    public void setDraftType(String draftType) {
        this.draftType = draftType;
    }

    /**
     * 获取干预草稿正文结构化 JSON。
     *
     * @return 正文 JSON
     */
    public String getContentJson() {
        return contentJson;
    }

    /**
     * 设置干预草稿正文结构化 JSON。
     *
     * @param contentJson 正文 JSON
     */
    public void setContentJson(String contentJson) {
        this.contentJson = contentJson;
    }

    /**
     * 获取循证引文依据 JSON 数组。
     *
     * @return 引文 JSON
     */
    public String getCitationsJson() {
        return citationsJson;
    }

    /**
     * 设置循证引文依据 JSON 数组。
     *
     * @param citationsJson 引文 JSON
     */
    public void setCitationsJson(String citationsJson) {
        this.citationsJson = citationsJson;
    }

    /**
     * 获取干预草稿状态。
     *
     * @return 草稿状态
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设置干预草稿状态。
     *
     * @param status 草稿状态
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 获取审核人标识。
     *
     * @return 审核人
     */
    public String getReviewedBy() {
        return reviewedBy;
    }

    /**
     * 设置审核人标识。
     *
     * @param reviewedBy 审核人
     */
    public void setReviewedBy(String reviewedBy) {
        this.reviewedBy = reviewedBy;
    }

    /**
     * 获取审核时间。
     *
     * @return 审核时间
     */
    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    /**
     * 设置审核时间。
     *
     * @param reviewedAt 审核时间
     */
    public void setReviewedAt(LocalDateTime reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    /**
     * 获取草稿创建时间。
     *
     * @return 创建时间
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * 设置草稿创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
