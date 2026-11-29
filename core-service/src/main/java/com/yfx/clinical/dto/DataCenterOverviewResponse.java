package com.yfx.clinical.dto;

import java.util.Map;

/**
 * 医疗 AI 数据中心全景大盘概览响应数据传输对象。
 *
 * @param totalPatients 全库纳管患者总数
 * @param totalEncounters 就诊记录总数
 * @param totalDiagnoses ICD-10 诊断总数
 * @param totalMedications 用药医嘱总数
 * @param totalReports 检验检查报告总数
 * @param totalDocuments 病历文书总数
 * @param averageQualityScore 患者平均数据完整度得分（0.0 ~ 100.0）
 * @param missingDomainCounts 各维度缺失患者数量汇总统计
 */
public record DataCenterOverviewResponse(
        Long totalPatients,
        Long totalEncounters,
        Long totalDiagnoses,
        Long totalMedications,
        Long totalReports,
        Long totalDocuments,
        Double averageQualityScore,
        Map<String, Long> missingDomainCounts
) {
}
