package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 全维临床数据包原子落库提交请求参数。
 *
 * @param patientId 患者主键 ID（若为空则通过 patientPseudoId 检索）
 * @param patientPseudoId 脱敏患者虚拟唯一标识
 * @param encounter 本次就诊记录（可选）
 * @param diagnoses 诊断列表（可选）
 * @param medications 用药医嘱列表（可选）
 * @param reports 检验检查报告列表（可选）
 * @param documents 病历文书列表（可选）
 * @param metrics 结构化临床指标列表（可选）
 * @param connectorId 关联连接器 ID（可选）
 * @param batchNo 关联接入治理批次流水号（可选）
 */
public record CommitClinicalBundleRequest(
        Long patientId,
        String patientPseudoId,
        EncounterRequest encounter,
        List<DiagnosisRequest> diagnoses,
        List<MedicationRequest> medications,
        List<LabReportRequest> reports,
        List<ClinicalDocumentRequest> documents,
        List<MetricRequest> metrics,
        Long connectorId,
        String batchNo
) {

    /**
     * 就诊记录提交载荷。
     *
     * @param encounterNo 就诊流水号
     * @param encounterType 就诊类型（OUTPATIENT/INPATIENT/EMERGENCY/FOLLOWUP）
     * @param department 就诊科室
     * @param attendingDoctor 经治医生
     * @param visitAt 就诊时间字符串
     * @param dischargeAt 出院时间字符串
     * @param chiefComplaint 主诉
     * @param rawEventId 原始事件 ID
     */
    public record EncounterRequest(
            @NotNull String encounterNo,
            @NotNull String encounterType,
            @NotNull String department,
            String attendingDoctor,
            @NotNull String visitAt,
            String dischargeAt,
            String chiefComplaint,
            Long rawEventId
    ) {
        /**
         * 便捷全参构造函数（支持传入 LocalDateTime）。
         *
         * @param encounterNo 就诊流水号
         * @param encounterType 就诊类型
         * @param department 就诊科室
         * @param attendingDoctor 经治医生
         * @param visitAt 就诊时间对象
         * @param dischargeAt 出院时间对象
         * @param chiefComplaint 主诉
         * @param rawEventId 原始事件 ID
         */
        public EncounterRequest(
                String encounterNo,
                String encounterType,
                String department,
                String attendingDoctor,
                LocalDateTime visitAt,
                LocalDateTime dischargeAt,
                String chiefComplaint,
                Long rawEventId
        ) {
            this(
                    encounterNo,
                    encounterType,
                    department,
                    attendingDoctor,
                    visitAt != null ? visitAt.toString() : null,
                    dischargeAt != null ? dischargeAt.toString() : null,
                    chiefComplaint,
                    rawEventId
            );
        }
    }

    /**
     * 诊断提交载荷。
     *
     * @param icd10Code ICD-10 疾病编码
     * @param diseaseName 疾病中文名称
     * @param diagnosisType 诊断分类（PRIMARY/COMORBIDITY/COMPLICATION）
     * @param diagnosedAt 确诊时间字符串
     * @param sourceStatus 来源状态（CONFIRMED/AI_EXTRACTED）
     * @param rawEventId 原始事件 ID
     */
    public record DiagnosisRequest(
            @NotNull String icd10Code,
            @NotNull String diseaseName,
            String diagnosisType,
            @NotNull String diagnosedAt,
            String sourceStatus,
            Long rawEventId
    ) {
        /**
         * 便捷构造函数（支持传入 LocalDateTime）。
         *
         * @param icd10Code ICD-10 编码
         * @param diseaseName 疾病名称
         * @param diagnosisType 诊断分类
         * @param diagnosedAt 确诊时间对象
         * @param sourceStatus 来源状态
         * @param rawEventId 原始事件 ID
         */
        public DiagnosisRequest(
                String icd10Code,
                String diseaseName,
                String diagnosisType,
                LocalDateTime diagnosedAt,
                String sourceStatus,
                Long rawEventId
        ) {
            this(
                    icd10Code,
                    diseaseName,
                    diagnosisType,
                    diagnosedAt != null ? diagnosedAt.toString() : null,
                    sourceStatus,
                    rawEventId
            );
        }
    }

    /**
     * 用药医嘱提交载荷。
     *
     * @param drugName 药品商品名
     * @param genericName 标准通用名
     * @param dosage 规格剂量
     * @param frequency 用药频次
     * @param route 给药途径
     * @param startDate 起始日期字符串
     * @param endDate 终止日期字符串
     * @param status 状态（ACTIVE/STOPPED/AI_EXTRACTED）
     * @param rawEventId 原始事件 ID
     */
    public record MedicationRequest(
            @NotNull String drugName,
            @NotNull String genericName,
            @NotNull String dosage,
            @NotNull String frequency,
            String route,
            @NotNull String startDate,
            String endDate,
            String status,
            Long rawEventId
    ) {
        /**
         * 便捷构造函数（支持传入 LocalDate）。
         *
         * @param drugName 药品商品名
         * @param genericName 标准通用名
         * @param dosage 规格剂量
         * @param frequency 用药频次
         * @param route 给药途径
         * @param startDate 起始日期对象
         * @param endDate 终止日期对象
         * @param status 状态
         * @param rawEventId 原始事件 ID
         */
        public MedicationRequest(
                String drugName,
                String genericName,
                String dosage,
                String frequency,
                String route,
                LocalDate startDate,
                LocalDate endDate,
                String status,
                Long rawEventId
        ) {
            this(
                    drugName,
                    genericName,
                    dosage,
                    frequency,
                    route,
                    startDate != null ? startDate.toString() : null,
                    endDate != null ? endDate.toString() : null,
                    status,
                    rawEventId
            );
        }
    }

    /**
     * 检验检查报告提交载荷。
     *
     * @param reportType 报告类型（LAB/IMAGING/ECG）
     * @param reportName 报告名称
     * @param summaryText 结论摘要
     * @param itemsJson 明细 JSON
     * @param reportedAt 出具时间字符串
     * @param abnormalFlag 异常标识（NORMAL/ABNORMAL/CRITICAL）
     * @param rawEventId 原始事件 ID
     */
    public record LabReportRequest(
            @NotNull String reportType,
            @NotNull String reportName,
            String summaryText,
            String itemsJson,
            @NotNull String reportedAt,
            String abnormalFlag,
            Long rawEventId
    ) {
        /**
         * 便捷构造函数（支持传入 LocalDateTime）。
         *
         * @param reportType 报告类型
         * @param reportName 报告名称
         * @param summaryText 结论摘要
         * @param itemsJson 明细 JSON
         * @param reportedAt 出具时间对象
         * @param abnormalFlag 异常标识
         * @param rawEventId 原始事件 ID
         */
        public LabReportRequest(
                String reportType,
                String reportName,
                String summaryText,
                String itemsJson,
                LocalDateTime reportedAt,
                String abnormalFlag,
                Long rawEventId
        ) {
            this(
                    reportType,
                    reportName,
                    summaryText,
                    itemsJson,
                    reportedAt != null ? reportedAt.toString() : null,
                    abnormalFlag,
                    rawEventId
            );
        }
    }

    /**
     * 病历文书提交载荷。
     *
     * @param docType 文书类型（ADMISSION/PROGRESS/DISCHARGE/OUTPATIENT_NOTE）
     * @param title 标题
     * @param contentText 正文纯文本
     * @param structuredJson AI 结构化特征 JSON
     * @param authoredAt 书写签署时间字符串
     * @param rawEventId 原始事件 ID
     */
    public record ClinicalDocumentRequest(
            @NotNull String docType,
            @NotNull String title,
            @NotNull String contentText,
            String structuredJson,
            @NotNull String authoredAt,
            Long rawEventId
    ) {
        /**
         * 便捷构造函数（支持传入 LocalDateTime）。
         *
         * @param docType 文书类型
         * @param title 标题
         * @param contentText 正文内容
         * @param structuredJson 结构化 JSON
         * @param authoredAt 书写时间对象
         * @param rawEventId 原始事件 ID
         */
        public ClinicalDocumentRequest(
                String docType,
                String title,
                String contentText,
                String structuredJson,
                LocalDateTime authoredAt,
                Long rawEventId
        ) {
            this(
                    docType,
                    title,
                    contentText,
                    structuredJson,
                    authoredAt != null ? authoredAt.toString() : null,
                    rawEventId
            );
        }
    }

    /**
     * 临床指标提交载荷。
     *
     * @param diseaseCode 专病编码（如 T2DM、HTN）
     * @param rawEventId 原始事件 ID
     * @param sourceSystem 数据来源系统
     * @param externalCode 外部指标编码
     * @param sourceUnit 原始工程单位
     * @param value 测量数值
     * @param measuredAt 测量时间字符串
     * @param source 数据来源类型
     * @param processedBy 处理通道
     * @param contextTagsJson 上下文标签 JSON
     */
    public record MetricRequest(
            String diseaseCode,
            Long rawEventId,
            String sourceSystem,
            @NotNull String externalCode,
            @NotNull String sourceUnit,
            @NotNull Double value,
            String measuredAt,
            String source,
            String processedBy,
            String contextTagsJson
    ) {
        /**
         * 便捷构造函数（支持传入 LocalDateTime）。
         *
         * @param diseaseCode 专病编码
         * @param rawEventId 原始事件 ID
         * @param sourceSystem 数据来源系统
         * @param externalCode 外部指标编码
         * @param sourceUnit 原始单位
         * @param value 测量数值
         * @param measuredAt 测量时间对象
         * @param source 数据来源说明
         * @param processedBy 处理通道
         * @param contextTagsJson 上下文标签
         */
        public MetricRequest(
                String diseaseCode,
                Long rawEventId,
                String sourceSystem,
                String externalCode,
                String sourceUnit,
                Double value,
                LocalDateTime measuredAt,
                String source,
                String processedBy,
                String contextTagsJson
        ) {
            this(
                    diseaseCode,
                    rawEventId,
                    sourceSystem,
                    externalCode,
                    sourceUnit,
                    value,
                    measuredAt != null ? measuredAt.toString() : null,
                    source,
                    processedBy,
                    contextTagsJson
            );
        }
    }
}
