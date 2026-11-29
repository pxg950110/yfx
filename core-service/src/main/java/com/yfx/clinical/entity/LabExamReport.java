package com.yfx.clinical.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 检验检查报告实体，映射 clinical.lab_exam_report 表。
 * 覆盖生化检验、影像检查（CT/MRI/超声）及心电图报告明细与异常标识。
 */
@Entity
@Table(name = "lab_exam_report", schema = "clinical")
public class LabExamReport {

    /**
     * 默认检验明细空列表 JSON。
     */
    public static final String DEFAULT_ITEMS_JSON = "[]";

    /**
     * 正常结论标识。
     */
    public static final String FLAG_NORMAL = "NORMAL";

    /**
     * 异常结论标识。
     */
    public static final String FLAG_ABNORMAL = "ABNORMAL";

    /**
     * 危急值结论标识。
     */
    public static final String FLAG_CRITICAL = "CRITICAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "encounter_id")
    private Long encounterId;

    @Column(name = "report_type", nullable = false, length = 32)
    private String reportType;

    @Column(name = "report_name", nullable = false, length = 128)
    private String reportName;

    @Column(name = "summary_text", columnDefinition = "TEXT")
    private String summaryText;

    @Column(name = "items_json", nullable = false, columnDefinition = "TEXT")
    private String itemsJson = DEFAULT_ITEMS_JSON;

    @Column(name = "reported_at", nullable = false)
    private LocalDateTime reportedAt;

    @Column(name = "abnormal_flag", nullable = false, length = 16)
    private String abnormalFlag = FLAG_NORMAL;

    @Column(name = "raw_event_id")
    private Long rawEventId;

    /**
     * 默认无参构造函数。
     */
    public LabExamReport() {
    }

    /**
     * 获取报告 ID。
     *
     * @return 报告 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置报告 ID。
     *
     * @param id 报告 ID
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
     * 获取报告大类（LAB / IMAGING / ECG）。
     *
     * @return 报告大类
     */
    public String getReportType() {
        return reportType;
    }

    /**
     * 设置报告大类。
     *
     * @param reportType 报告大类
     */
    public void setReportType(String reportType) {
        this.reportType = reportType;
    }

    /**
     * 获取报告单具体名称。
     *
     * @return 报告名称
     */
    public String getReportName() {
        return reportName;
    }

    /**
     * 设置报告单具体名称。
     *
     * @param reportName 报告名称
     */
    public void setReportName(String reportName) {
        this.reportName = reportName;
    }

    /**
     * 获取报告结论/专家总结摘要。
     *
     * @return 总结文本
     */
    public String getSummaryText() {
        return summaryText;
    }

    /**
     * 设置报告结论/专家总结摘要。
     *
     * @param summaryText 总结文本
     */
    public void setSummaryText(String summaryText) {
        this.summaryText = summaryText;
    }

    /**
     * 获取检验检查项目明细 JSON 字符串。
     *
     * @return 明细 JSON
     */
    public String getItemsJson() {
        return itemsJson;
    }

    /**
     * 设置检验检查项目明细 JSON 字符串。
     *
     * @param itemsJson 明细 JSON
     */
    public void setItemsJson(String itemsJson) {
        this.itemsJson = itemsJson;
    }

    /**
     * 获取出具报告的时间。
     *
     * @return 出具时间
     */
    public LocalDateTime getReportedAt() {
        return reportedAt;
    }

    /**
     * 设置出具报告的时间。
     *
     * @param reportedAt 出具时间
     */
    public void setReportedAt(LocalDateTime reportedAt) {
        this.reportedAt = reportedAt;
    }

    /**
     * 获取异常标记（NORMAL / ABNORMAL / CRITICAL）。
     *
     * @return 异常标记
     */
    public String getAbnormalFlag() {
        return abnormalFlag;
    }

    /**
     * 设置异常标记。
     *
     * @param abnormalFlag 异常标记
     */
    public void setAbnormalFlag(String abnormalFlag) {
        this.abnormalFlag = abnormalFlag;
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
