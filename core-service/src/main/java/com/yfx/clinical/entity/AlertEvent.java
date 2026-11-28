package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 临床指标异常与风险预警事件实体。
 */
@Entity
@Table(name = "alert_event", schema = "clinical")
public class AlertEvent {

    /**
     * 预警级别：严重危急值。
     */
    public static final String SEVERITY_CRITICAL = "CRITICAL";

    /**
     * 预警级别：普通异常警告。
     */
    public static final String SEVERITY_WARNING = "WARNING";

    /**
     * 触发规则：阈值危急预警。
     */
    public static final String RULE_THRESHOLD_CRITICAL = "THRESHOLD_CRITICAL";

    /**
     * 触发规则：阈值黄色预警。
     */
    public static final String RULE_THRESHOLD_WARNING = "THRESHOLD_WARNING";

    /**
     * 处理状态：待处理。
     */
    public static final String STATUS_PENDING = "PENDING";

    /**
     * 处理状态：已处理。
     */
    public static final String STATUS_RESOLVED = "RESOLVED";

    /**
     * 处理状态：已忽略。
     */
    public static final String STATUS_DISMISSED = "DISMISSED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "disease_id", nullable = false)
    private Long diseaseId;

    @Column(name = "metric_record_id", nullable = false)
    private Long metricRecordId;

    @Column(nullable = false)
    private String severity;

    @Column(name = "rule_code", nullable = false)
    private String ruleCode;

    @Column(nullable = false)
    private String message;

    @Column(nullable = false)
    private String status = STATUS_PENDING;

    @Column(name = "handled_by")
    private String handledBy;

    @Column(name = "handled_at")
    private LocalDateTime handledAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /**
     * 默认无参构造函数。
     */
    public AlertEvent() {
    }

    /**
     * 获取预警主键 ID。
     *
     * @return 预警 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置预警主键 ID。
     *
     * @param id 预警 ID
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
     * 获取关联的专病模板 ID。
     *
     * @return 专病模板 ID
     */
    public Long getDiseaseId() {
        return diseaseId;
    }

    /**
     * 设置关联的专病模板 ID。
     *
     * @param diseaseId 专病模板 ID
     */
    public void setDiseaseId(Long diseaseId) {
        this.diseaseId = diseaseId;
    }

    /**
     * 获取触发预警的指标记录 ID。
     *
     * @return 指标记录 ID
     */
    public Long getMetricRecordId() {
        return metricRecordId;
    }

    /**
     * 设置触发预警的指标记录 ID。
     *
     * @param metricRecordId 指标记录 ID
     */
    public void setMetricRecordId(Long metricRecordId) {
        this.metricRecordId = metricRecordId;
    }

    /**
     * 获取预警严重程度（CRITICAL / WARNING）。
     *
     * @return 预警严重程度
     */
    public String getSeverity() {
        return severity;
    }

    /**
     * 设置预警严重程度。
     *
     * @param severity 预警严重程度
     */
    public void setSeverity(String severity) {
        this.severity = severity;
    }

    /**
     * 获取触发预警的规则编码。
     *
     * @return 规则编码
     */
    public String getRuleCode() {
        return ruleCode;
    }

    /**
     * 设置触发预警的规则编码。
     *
     * @param ruleCode 规则编码
     */
    public void setRuleCode(String ruleCode) {
        this.ruleCode = ruleCode;
    }

    /**
     * 获取预警描述消息。
     *
     * @return 预警消息
     */
    public String getMessage() {
        return message;
    }

    /**
     * 设置预警描述消息。
     *
     * @param message 预警消息
     */
    public void setMessage(String message) {
        this.message = message;
    }

    /**
     * 获取预警处置状态（PENDING / RESOLVED / DISMISSED）。
     *
     * @return 处置状态
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设置预警处置状态。
     *
     * @param status 处置状态
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 获取处置人员工号或标识。
     *
     * @return 处置人员
     */
    public String getHandledBy() {
        return handledBy;
    }

    /**
     * 设置处置人员工号或标识。
     *
     * @param handledBy 处置人员
     */
    public void setHandledBy(String handledBy) {
        this.handledBy = handledBy;
    }

    /**
     * 获取处置完成时间。
     *
     * @return 处置时间
     */
    public LocalDateTime getHandledAt() {
        return handledAt;
    }

    /**
     * 设置处置完成时间。
     *
     * @param handledAt 处置时间
     */
    public void setHandledAt(LocalDateTime handledAt) {
        this.handledAt = handledAt;
    }

    /**
     * 获取预警生成时间。
     *
     * @return 创建时间
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * 设置预警生成时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
