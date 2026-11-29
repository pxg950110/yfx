package com.yfx.clinical.dto;

import java.util.List;

/**
 * 脱敏患者临床数据全貌响应数据传输对象。
 * 严禁包含患者姓名、明文/掩码手机号、精确出生日期、院内病历号等个人身份可识别信息（PII）。
 *
 * @param patientPseudoId 脱敏患者虚拟唯一标识
 * @param gender 性别
 * @param ageGroup 年龄分段（如 40-49、50-59）
 * @param baselineJson 基线数据 JSON
 * @param snapshots 专病特征快照列表
 * @param recentMetrics 最近临床指标记录列表
 * @param pendingAlerts 待处理预警事件列表
 * @param encounters 脱敏就诊记录列表（已抹除经治医师等 PII）
 * @param diagnoses 诊断列表
 * @param medications 用药医嘱列表
 * @param recentReports 最近检验检查报告列表
 * @param clinicalNoteSummaries 病历文书记录列表
 * @param dataQualityScore 数据质量完整度得分（0 ~ 100）
 */
public record DeidentifiedPatientSummaryResponse(
        String patientPseudoId,
        String gender,
        String ageGroup,
        String baselineJson,
        List<DiseaseFeatureSnapshotResponse> snapshots,
        List<MetricRecordResponse> recentMetrics,
        List<AlertEventResponse> pendingAlerts,
        List<ClinicalEncounterResponse> encounters,
        List<PatientDiagnosisResponse> diagnoses,
        List<MedicationOrderResponse> medications,
        List<LabExamReportResponse> recentReports,
        List<ClinicalDocumentResponse> clinicalNoteSummaries,
        Integer dataQualityScore
) {

    /**
     * 向后兼容 7 参数构造函数（供历史单元测试调用）。
     *
     * @param patientPseudoId 脱敏患者虚拟唯一标识
     * @param gender 性别
     * @param ageGroup 年龄分段
     * @param baselineJson 基线数据 JSON
     * @param snapshots 专病特征快照列表
     * @param recentMetrics 最近临床指标记录列表
     * @param pendingAlerts 待处理预警事件列表
     */
    public DeidentifiedPatientSummaryResponse(
            String patientPseudoId,
            String gender,
            String ageGroup,
            String baselineJson,
            List<DiseaseFeatureSnapshotResponse> snapshots,
            List<MetricRecordResponse> recentMetrics,
            List<AlertEventResponse> pendingAlerts
    ) {
        this(
                patientPseudoId,
                gender,
                ageGroup,
                baselineJson,
                snapshots,
                recentMetrics,
                pendingAlerts,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                0
        );
    }
}
