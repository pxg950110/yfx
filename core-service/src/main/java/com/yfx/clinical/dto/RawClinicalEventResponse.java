package com.yfx.clinical.dto;

import com.yfx.clinical.entity.RawClinicalEvent;

import java.time.LocalDateTime;

/**
 * 原始临床事件响应数据传输对象。
 *
 * @param id 事件主键 ID
 * @param sourceSystem 数据源系统
 * @param externalEventId 外部事件唯一标识
 * @param patientRef 患者唯一编号或脱敏引用
 * @param eventType 业务事件类型
 * @param payloadJson 原始结构化数据 JSON
 * @param rawText 原始非结构化自由文本
 * @param processStatus 事件处理状态
 * @param receivedAt 接收时间
 */
public record RawClinicalEventResponse(
        Long id,
        String sourceSystem,
        String externalEventId,
        String patientRef,
        String eventType,
        String payloadJson,
        String rawText,
        String processStatus,
        LocalDateTime receivedAt
) {

    /**
     * 将原始临床事件实体转换为响应 DTO。
     *
     * @param entity 原始事件实体
     * @return 响应 DTO
     */
    public static RawClinicalEventResponse from(RawClinicalEvent entity) {
        if (entity == null) {
            return null;
        }
        return new RawClinicalEventResponse(
                entity.getId(),
                entity.getSourceSystem(),
                entity.getExternalEventId(),
                entity.getPatientRef(),
                entity.getEventType(),
                entity.getPayloadJson(),
                entity.getRawText(),
                entity.getProcessStatus(),
                entity.getReceivedAt()
        );
    }
}
