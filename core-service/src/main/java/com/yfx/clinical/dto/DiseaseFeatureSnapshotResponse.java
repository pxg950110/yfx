package com.yfx.clinical.dto;

import com.yfx.clinical.entity.DiseaseFeatureSnapshot;

import java.time.LocalDateTime;

/**
 * 专病特征快照响应数据传输对象。
 *
 * @param id 快照主键 ID
 * @param patientId 患者主键 ID
 * @param diseaseId 专病模板主键 ID
 * @param windowDays 滑动窗口天数
 * @param metricsSummaryJson 指标聚合统计 JSON
 * @param derivedTagsJson 衍生临床标签 JSON
 * @param riskLevel 综合风险等级
 * @param computedAt 计算生成时间
 */
public record DiseaseFeatureSnapshotResponse(
        Long id,
        Long patientId,
        Long diseaseId,
        Integer windowDays,
        String metricsSummaryJson,
        String derivedTagsJson,
        String riskLevel,
        LocalDateTime computedAt
) {

    /**
     * 将专病特征快照实体转换为响应 DTO。
     *
     * @param entity 特征快照实体
     * @return 响应 DTO
     */
    public static DiseaseFeatureSnapshotResponse from(DiseaseFeatureSnapshot entity) {
        if (entity == null) {
            return null;
        }
        return new DiseaseFeatureSnapshotResponse(
                entity.getId(),
                entity.getPatientId(),
                entity.getDiseaseId(),
                entity.getWindowDays(),
                entity.getMetricsSummaryJson(),
                entity.getDerivedTagsJson(),
                entity.getRiskLevel(),
                entity.getComputedAt()
        );
    }
}
