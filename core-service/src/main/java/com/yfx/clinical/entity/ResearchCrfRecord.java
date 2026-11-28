package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 临床科研 CRF（病例报告表）数据记录实体。
 */
@Entity
@Table(name = "research_crf_record", schema = "clinical")
public class ResearchCrfRecord {

    /**
     * 默认溯源元数据 JSON 占位符。
     */
    public static final String DEFAULT_PROVENANCE_JSON = "{}";

    /**
     * 质控状态：自动填报对齐。
     */
    public static final String QC_STATUS_AUTO_FILLED = "AUTO_FILLED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "subject_id", nullable = false)
    private Long subjectId;

    @Column(name = "visit_code", nullable = false)
    private String visitCode;

    @Column(name = "values_json", nullable = false)
    private String valuesJson;

    @Column(name = "provenance_json", nullable = false)
    private String provenanceJson = DEFAULT_PROVENANCE_JSON;

    @Column(name = "qc_status", nullable = false)
    private String qcStatus = QC_STATUS_AUTO_FILLED;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public ResearchCrfRecord() {
    }

    /**
     * 获取 CRF 记录主键 ID。
     *
     * @return CRF 记录 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置 CRF 记录主键 ID。
     *
     * @param id CRF 记录 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取关联科研项目 ID。
     *
     * @return 项目 ID
     */
    public Long getProjectId() {
        return projectId;
    }

    /**
     * 设置关联科研项目 ID。
     *
     * @param projectId 项目 ID
     */
    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    /**
     * 获取关联受试者主键 ID。
     *
     * @return 受试者 ID
     */
    public Long getSubjectId() {
        return subjectId;
    }

    /**
     * 设置关联受试者主键 ID。
     *
     * @param subjectId 受试者 ID
     */
    public void setSubjectId(Long subjectId) {
        this.subjectId = subjectId;
    }

    /**
     * 获取访视编码（如 BASELINE, V1 等）。
     *
     * @return 访视编码
     */
    public String getVisitCode() {
        return visitCode;
    }

    /**
     * 设置访视编码。
     *
     * @param visitCode 访视编码
     */
    public void setVisitCode(String visitCode) {
        this.visitCode = visitCode;
    }

    /**
     * 获取 CRF 填报变量键值 JSON。
     *
     * @return 变量键值 JSON
     */
    public String getValuesJson() {
        return valuesJson;
    }

    /**
     * 设置 CRF 填报变量键值 JSON。
     *
     * @param valuesJson 变量键值 JSON
     */
    public void setValuesJson(String valuesJson) {
        this.valuesJson = valuesJson;
    }

    /**
     * 获取数据来源溯源信息 JSON。
     *
     * @return 溯源 JSON
     */
    public String getProvenanceJson() {
        return provenanceJson;
    }

    /**
     * 设置数据来源溯源信息 JSON。
     *
     * @param provenanceJson 溯源 JSON
     */
    public void setProvenanceJson(String provenanceJson) {
        this.provenanceJson = provenanceJson;
    }

    /**
     * 获取质控与审核状态。
     *
     * @return 质控状态
     */
    public String getQcStatus() {
        return qcStatus;
    }

    /**
     * 设置质控与审核状态。
     *
     * @param qcStatus 质控状态
     */
    public void setQcStatus(String qcStatus) {
        this.qcStatus = qcStatus;
    }

    /**
     * 获取最近更新时间。
     *
     * @return 更新时间
     */
    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    /**
     * 设置最近更新时间。
     *
     * @param updatedAt 更新时间
     */
    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
