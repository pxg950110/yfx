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
 */
public record DeidentifiedPatientSummaryResponse(
        String patientPseudoId,
        String gender,
        String ageGroup,
        String baselineJson,
        List<DiseaseFeatureSnapshotResponse> snapshots,
        List<MetricRecordResponse> recentMetrics,
        List<AlertEventResponse> pendingAlerts
) {
}
