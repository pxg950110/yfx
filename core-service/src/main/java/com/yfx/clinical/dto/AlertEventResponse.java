package com.yfx.clinical.dto;

import com.yfx.clinical.entity.AlertEvent;

import java.time.LocalDateTime;

/**
 * 临床指标异常预警响应数据传输对象。
 *
 * @param id 预警主键 ID
 * @param patientId 患者 ID
 * @param diseaseId 专病模板 ID
 * @param metricRecordId 触发预警的指标记录 ID
 * @param severity 严重级别（CRITICAL / WARNING）
 * @param ruleCode 触发规则编码
 * @param message 预警描述信息
 * @param status 处置状态（PENDING / RESOLVED / DISMISSED）
 * @param handledBy 处置人员标识
 * @param handledAt 处置时间
 * @param createdAt 预警生成时间
 */
public record AlertEventResponse(
        Long id,
        Long patientId,
        Long diseaseId,
        Long metricRecordId,
        String severity,
        String ruleCode,
        String message,
        String status,
        String handledBy,
        LocalDateTime handledAt,
        LocalDateTime createdAt
) {

    /**
     * 将预警实体转换为响应 DTO。
     *
     * @param entity 预警实体
     * @return 响应 DTO
     */
    public static AlertEventResponse from(AlertEvent entity) {
        if (entity == null) {
            return null;
        }
        return new AlertEventResponse(
                entity.getId(),
                entity.getPatientId(),
                entity.getDiseaseId(),
                entity.getMetricRecordId(),
                entity.getSeverity(),
                entity.getRuleCode(),
                entity.getMessage(),
                entity.getStatus(),
                entity.getHandledBy(),
                entity.getHandledAt(),
                entity.getCreatedAt()
        );
    }
}
