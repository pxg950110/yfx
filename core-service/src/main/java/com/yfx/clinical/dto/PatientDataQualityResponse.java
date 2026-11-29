package com.yfx.clinical.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 患者临床数据质量完整度评分响应数据传输对象。
 * 确定性量化满分 100 分：基线 15、就诊 15、诊断 20、用药 20、报告 15、指标 15。
 *
 * @param patientId 患者主键 ID
 * @param patientPseudoId 脱敏患者虚拟唯一标识
 * @param score 综合质量完整度得分（0 ~ 100）
 * @param baselineScore 基线人口学维度得分（满分 15）
 * @param encounterScore 就诊记录维度得分（满分 15）
 * @param diagnosisScore ICD-10诊断维度得分（满分 20）
 * @param medicationScore 用药医嘱维度得分（满分 20）
 * @param reportScore 检验检查报告维度得分（满分 15）
 * @param metricScore 监测指标序列维度得分（满分 15）
 * @param missingDomains 缺失数据维度提示标签列表
 * @param evaluatedAt 质量评估时间
 */
public record PatientDataQualityResponse(
        Long patientId,
        String patientPseudoId,
        Integer score,
        Integer baselineScore,
        Integer encounterScore,
        Integer diagnosisScore,
        Integer medicationScore,
        Integer reportScore,
        Integer metricScore,
        List<String> missingDomains,
        LocalDateTime evaluatedAt
) {
}
