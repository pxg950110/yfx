package com.yfx.clinical.dto;

/**
 * 全维临床仿真数据工厂生成结果响应数据传输对象。
 *
 * @param patientsCreated 新生成患者总数
 * @param encountersCreated 新生成临床就诊总数
 * @param diagnosesCreated 新生成诊断记录总数
 * @param medicationsCreated 新生成用药医嘱总数
 * @param reportsCreated 新生成检验检查报告总数
 * @param documentsCreated 新生成临床病历文书总数
 * @param metricsCreated 新生成结构化生理生化指标总数
 * @param batchNo 关联数据接入治理批次流水号
 * @param averageQualityScore 生成患者全景数据质量平均得分（0.0 ~ 100.0）
 */
public record SyntheticFactoryResponse(
        int patientsCreated,
        int encountersCreated,
        int diagnosesCreated,
        int medicationsCreated,
        int reportsCreated,
        int documentsCreated,
        int metricsCreated,
        String batchNo,
        Double averageQualityScore
) {
}
