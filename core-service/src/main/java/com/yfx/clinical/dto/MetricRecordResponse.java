package com.yfx.clinical.dto;

import com.yfx.clinical.entity.MetricRecord;

import java.time.LocalDateTime;

/**
 * 专病标准临床指标记录响应数据传输对象。
 *
 * @param id 指标记录主键 ID
 * @param patientId 患者 ID
 * @param diseaseId 专病模板 ID
 * @param rawEventId 原始事件 ID
 * @param metricCode 标准指标编码
 * @param valueNum 归一化数值
 * @param unit 标准工程单位
 * @param contextTagsJson 上下文标签 JSON
 * @param measuredAt 测量时间
 * @param source 数据来源类型
 * @param processedBy 处理通道
 * @param dedupKey 去重业务键
 * @param createdAt 记录创建时间
 */
public record MetricRecordResponse(
        Long id,
        Long patientId,
        Long diseaseId,
        Long rawEventId,
        String metricCode,
        Double valueNum,
        String unit,
        String contextTagsJson,
        LocalDateTime measuredAt,
        String source,
        String processedBy,
        String dedupKey,
        LocalDateTime createdAt
) {

    /**
     * 将指标记录实体转换为响应 DTO。
     *
     * @param entity 指标记录实体
     * @return 响应 DTO
     */
    public static MetricRecordResponse from(MetricRecord entity) {
        if (entity == null) {
            return null;
        }
        return new MetricRecordResponse(
                entity.getId(),
                entity.getPatientId(),
                entity.getDiseaseId(),
                entity.getRawEventId(),
                entity.getMetricCode(),
                entity.getValueNum(),
                entity.getUnit(),
                entity.getContextTagsJson(),
                entity.getMeasuredAt(),
                entity.getSource(),
                entity.getProcessedBy(),
                entity.getDedupKey(),
                entity.getCreatedAt()
        );
    }
}
