package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 临床病历文书实体，映射 clinical.clinical_document 表。
 * 存储入院记录、病程记录、出院小结、门诊病历原文及 AI 结构化特征结果。
 */
@Entity
@Table(name = "clinical_document", schema = "clinical")
public class ClinicalDocument {

    /**
     * 默认结构化结果空 JSON。
     */
    public static final String DEFAULT_STRUCTURED_JSON = "{}";

    /**
     * 入院记录。
     */
    public static final String DOC_TYPE_ADMISSION = "ADMISSION";

    /**
     * 病程记录。
     */
    public static final String DOC_TYPE_PROGRESS = "PROGRESS";

    /**
     * 出院小结。
     */
    public static final String DOC_TYPE_DISCHARGE = "DISCHARGE";

    /**
     * 门诊病历。
     */
    public static final String DOC_TYPE_OUTPATIENT_NOTE = "OUTPATIENT_NOTE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "encounter_id")
    private Long encounterId;

    @Column(name = "doc_type", nullable = false, length = 32)
    private String docType;

    @Column(name = "title", nullable = false, length = 256)
    private String title;

    @Column(name = "content_text", nullable = false, columnDefinition = "TEXT")
    private String contentText;

    @Column(name = "structured_json", nullable = false, columnDefinition = "TEXT")
    private String structuredJson = DEFAULT_STRUCTURED_JSON;

    @Column(name = "authored_at", nullable = false)
    private LocalDateTime authoredAt;

    @Column(name = "raw_event_id")
    private Long rawEventId;

    /**
     * 默认无参构造函数。
     */
    public ClinicalDocument() {
    }

    /**
     * 获取文书 ID。
     *
     * @return 文书 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置文书 ID。
     *
     * @param id 文书 ID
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
     * 获取关联就诊记录 ID。
     *
     * @return 就诊记录 ID
     */
    public Long getEncounterId() {
        return encounterId;
    }

    /**
     * 设置关联就诊记录 ID。
     *
     * @param encounterId 就诊记录 ID
     */
    public void setEncounterId(Long encounterId) {
        this.encounterId = encounterId;
    }

    /**
     * 获取文书类型（ADMISSION/PROGRESS/DISCHARGE/OUTPATIENT_NOTE）。
     *
     * @return 文书类型
     */
    public String getDocType() {
        return docType;
    }

    /**
     * 设置文书类型。
     *
     * @param docType 文书类型
     */
    public void setDocType(String docType) {
        this.docType = docType;
    }

    /**
     * 获取病历文书标题。
     *
     * @return 文书标题
     */
    public String getTitle() {
        return title;
    }

    /**
     * 设置病历文书标题。
     *
     * @param title 文书标题
     */
    public void setTitle(String title) {
        this.title = title;
    }

    /**
     * 获取病历文书完整纯文本内容。
     *
     * @return 文书正文文本
     */
    public String getContentText() {
        return contentText;
    }

    /**
     * 设置病历文书完整纯文本内容。
     *
     * @param contentText 文书正文文本
     */
    public void setContentText(String contentText) {
        this.contentText = contentText;
    }

    /**
     * 获取 AI 结构化特征提取结果 JSON。
     *
     * @return 结构化结果 JSON
     */
    public String getStructuredJson() {
        return structuredJson;
    }

    /**
     * 设置 AI 结构化特征提取结果 JSON。
     *
     * @param structuredJson 结构化结果 JSON
     */
    public void setStructuredJson(String structuredJson) {
        this.structuredJson = structuredJson;
    }

    /**
     * 获取病历书写/签署时间。
     *
     * @return 书写时间
     */
    public LocalDateTime getAuthoredAt() {
        return authoredAt;
    }

    /**
     * 设置病历书写/签署时间。
     *
     * @param authoredAt 书写时间
     */
    public void setAuthoredAt(LocalDateTime authoredAt) {
        this.authoredAt = authoredAt;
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
