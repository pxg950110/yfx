package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 结构化解析待人工审核条目实体。
 */
@Entity
@Table(name = "enrichment_review_queue", schema = "clinical")
public class EnrichmentReviewItem {

    /**
     * 审核状态：待审核。
     */
    public static final String STATUS_PENDING = "PENDING";

    /**
     * 审核状态：已通过/采纳。
     */
    public static final String STATUS_ACCEPTED = "ACCEPTED";

    /**
     * 审核状态：已驳回。
     */
    public static final String STATUS_REJECTED = "REJECTED";

    /**
     * 默认推断标签 JSON 数组占位符。
     */
    public static final String DEFAULT_TAGS_JSON = "[]";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "raw_event_id", nullable = false)
    private Long rawEventId;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "disease_code", nullable = false)
    private String diseaseCode;

    @Column(name = "proposed_payload_json", nullable = false)
    private String proposedPayloadJson;

    @Column(name = "inferred_tags_json", nullable = false)
    private String inferredTagsJson = DEFAULT_TAGS_JSON;

    @Column(nullable = false)
    private Double confidence;

    @Column(name = "evidence_excerpt")
    private String evidenceExcerpt;

    @Column(name = "review_status", nullable = false)
    private String reviewStatus = STATUS_PENDING;

    @Column(name = "reviewed_by")
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public EnrichmentReviewItem() {
    }

    /**
     * 获取审核条目主键 ID。
     *
     * @return 审核条目主键 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置审核条目主键 ID。
     *
     * @param id 审核条目主键 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取关联的原始事件 ID。
     *
     * @return 原始事件 ID
     */
    public Long getRawEventId() {
        return rawEventId;
    }

    /**
     * 设置关联的原始事件 ID。
     *
     * @param rawEventId 原始事件 ID
     */
    public void setRawEventId(Long rawEventId) {
        this.rawEventId = rawEventId;
    }

    /**
     * 获取关联的患者主键 ID。
     *
     * @return 患者主键 ID
     */
    public Long getPatientId() {
        return patientId;
    }

    /**
     * 设置关联的患者主键 ID。
     *
     * @param patientId 患者主键 ID
     */
    public void setPatientId(Long patientId) {
        this.patientId = patientId;
    }

    /**
     * 获取疾病编码。
     *
     * @return 疾病编码
     */
    public String getDiseaseCode() {
        return diseaseCode;
    }

    /**
     * 设置疾病编码。
     *
     * @param diseaseCode 疾病编码
     */
    public void setDiseaseCode(String diseaseCode) {
        this.diseaseCode = diseaseCode;
    }

    /**
     * 获取推荐拟合的结构化指标 JSON。
     *
     * @return 推荐结构化载荷 JSON
     */
    public String getProposedPayloadJson() {
        return proposedPayloadJson;
    }

    /**
     * 设置推荐拟合的结构化指标 JSON。
     *
     * @param proposedPayloadJson 推荐结构化载荷 JSON
     */
    public void setProposedPayloadJson(String proposedPayloadJson) {
        this.proposedPayloadJson = proposedPayloadJson;
    }

    /**
     * 获取推断的特征标签列表 JSON。
     *
     * @return 推断标签 JSON
     */
    public String getInferredTagsJson() {
        return inferredTagsJson;
    }

    /**
     * 设置推断的特征标签列表 JSON。
     *
     * @param inferredTagsJson 推断标签 JSON
     */
    public void setInferredTagsJson(String inferredTagsJson) {
        this.inferredTagsJson = inferredTagsJson;
    }

    /**
     * 获取 AI 结构化提取置信度。
     *
     * @return 置信度（0.0 ~ 1.0）
     */
    public Double getConfidence() {
        return confidence;
    }

    /**
     * 设置 AI 结构化提取置信度。
     *
     * @param confidence 置信度
     */
    public void setConfidence(Double confidence) {
        this.confidence = confidence;
    }

    /**
     * 获取提取依据原文摘录。
     *
     * @return 原文证据摘录
     */
    public String getEvidenceExcerpt() {
        return evidenceExcerpt;
    }

    /**
     * 设置提取依据原文摘录。
     *
     * @param evidenceExcerpt 原文证据摘录
     */
    public void setEvidenceExcerpt(String evidenceExcerpt) {
        this.evidenceExcerpt = evidenceExcerpt;
    }

    /**
     * 获取人工审核状态。
     *
     * @return 审核状态（PENDING / ACCEPTED / REJECTED）
     */
    public String getReviewStatus() {
        return reviewStatus;
    }

    /**
     * 设置人工审核状态。
     *
     * @param reviewStatus 审核状态
     */
    public void setReviewStatus(String reviewStatus) {
        this.reviewStatus = reviewStatus;
    }

    /**
     * 获取审核人标识。
     *
     * @return 审核人标识
     */
    public String getReviewedBy() {
        return reviewedBy;
    }

    /**
     * 设置审核人标识。
     *
     * @param reviewedBy 审核人标识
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
     * 获取条目创建时间。
     *
     * @return 创建时间
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * 设置条目创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
