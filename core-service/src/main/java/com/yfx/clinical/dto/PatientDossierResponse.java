package com.yfx.clinical.dto;

import java.util.List;

/**
 * 医生端患者全维临床档案响应数据传输对象。
 * 聚合基础档案、数据质量评分、就诊记录、诊断、用药、检验检查报告、病历文书、指标记录及干预草稿。
 *
 * @param patient 患者基础档案响应
 * @param quality 数据质量完整度评分响应
 * @param encounters 历史就诊记录列表
 * @param diagnoses 确诊及 AI 提取诊断记录列表
 * @param medications 用药处方及医嘱列表
 * @param labExamReports 检验与检查报告详情列表
 * @param clinicalDocuments 病历文书原文及结构化记录列表
 * @param metrics 时序监测指标记录列表
 * @param interventionDrafts 临床干预建议草稿列表
 */
public record PatientDossierResponse(
        PatientProfileResponse patient,
        PatientDataQualityResponse quality,
        List<ClinicalEncounterResponse> encounters,
        List<PatientDiagnosisResponse> diagnoses,
        List<MedicationOrderResponse> medications,
        List<LabExamReportResponse> labExamReports,
        List<ClinicalDocumentResponse> clinicalDocuments,
        List<MetricRecordResponse> metrics,
        List<InterventionDraftResponse> interventionDrafts
) {
}
