package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 原始临床事件实体，保存来自 HIS、LIS、EMR 等系统的原始输入。
 */
@Entity
@Table(name = "raw_clinical_event", schema = "clinical")
public class RawClinicalEvent {

    /**
     * 处理状态：已接收。
     */
    public static final String STATUS_RECEIVED = "RECEIVED";

    /**
     * 处理状态：已处理。
     */
    public static final String STATUS_PROCESSED = "PROCESSED";

    /**
     * 处理状态：待人工审核。
     */
    public static final String STATUS_NEEDS_REVIEW = "NEEDS_REVIEW";

    /**
     * 默认载荷 JSON 占位符。
     */
    public static final String DEFAULT_PAYLOAD_JSON = "{}";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_system", nullable = false)
    private String sourceSystem;

    @Column(name = "external_event_id", nullable = false)
    private String externalEventId;

    @Column(name = "patient_ref", nullable = false)
    private String patientRef;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "payload_json", nullable = false)
    private String payloadJson = DEFAULT_PAYLOAD_JSON;

    @Column(name = "raw_text")
    private String rawText;

    @Column(name = "process_status", nullable = false)
    private String processStatus = STATUS_RECEIVED;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public RawClinicalEvent() {
    }

    /**
     * 获取事件主键 ID。
     *
     * @return 事件主键 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置事件主键 ID。
     *
     * @param id 事件主键 ID
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取数据源系统标识。
     *
     * @return 数据源系统
     */
    public String getSourceSystem() {
        return sourceSystem;
    }

    /**
     * 设置数据源系统标识。
     *
     * @param sourceSystem 数据源系统
     */
    public void setSourceSystem(String sourceSystem) {
        this.sourceSystem = sourceSystem;
    }

    /**
     * 获取外部系统事件唯一标识。
     *
     * @return 外部事件标识
     */
    public String getExternalEventId() {
        return externalEventId;
    }

    /**
     * 设置外部系统事件唯一标识。
     *
     * @param externalEventId 外部事件标识
     */
    public void setExternalEventId(String externalEventId) {
        this.externalEventId = externalEventId;
    }

    /**
     * 获取患者标识或引用。
     *
     * @return 患者引用标识
     */
    public String getPatientRef() {
        return patientRef;
    }

    /**
     * 设置患者标识或引用。
     *
     * @param patientRef 患者引用标识
     */
    public void setPatientRef(String patientRef) {
        this.patientRef = patientRef;
    }

    /**
     * 获取事件业务类型。
     *
     * @return 事件类型（如 LAB、EMR、DEVICE）
     */
    public String getEventType() {
        return eventType;
    }

    /**
     * 设置事件业务类型。
     *
     * @param eventType 事件类型
     */
    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    /**
     * 获取原始数据载荷 JSON。
     *
     * @return 载荷 JSON
     */
    public String getPayloadJson() {
        return payloadJson;
    }

    /**
     * 设置原始数据载荷 JSON。
     *
     * @param payloadJson 载荷 JSON
     */
    public void setPayloadJson(String payloadJson) {
        this.payloadJson = payloadJson;
    }

    /**
     * 获取非结构化自由文本。
     *
     * @return 原始自由文本
     */
    public String getRawText() {
        return rawText;
    }

    /**
     * 设置非结构化自由文本。
     *
     * @param rawText 原始自由文本
     */
    public void setRawText(String rawText) {
        this.rawText = rawText;
    }

    /**
     * 获取处理状态。
     *
     * @return 处理状态
     */
    public String getProcessStatus() {
        return processStatus;
    }

    /**
     * 设置处理状态。
     *
     * @param processStatus 处理状态
     */
    public void setProcessStatus(String processStatus) {
        this.processStatus = processStatus;
    }

    /**
     * 获取接收时间戳。
     *
     * @return 接收时间戳
     */
    public LocalDateTime getReceivedAt() {
        return receivedAt;
    }

    /**
     * 设置接收时间戳。
     *
     * @param receivedAt 接收时间戳
     */
    public void setReceivedAt(LocalDateTime receivedAt) {
        this.receivedAt = receivedAt;
    }
}
