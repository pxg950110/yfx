package com.yfx.clinical.dto;

import com.yfx.clinical.entity.InterventionDraft;

import java.time.LocalDateTime;

/**
 * 临床干预建议草稿响应数据传输对象。
 *
 * @param id 草稿主键 ID
 * @param patientId 关联患者主键 ID
 * @param diseaseId 关联专病模板主键 ID
 * @param sourceRunId AI 运行批次标识
 * @param draftType 干预草稿业务类型
 * @param contentJson 干预方案正文结构化 JSON
 * @param citationsJson 循证引文依据 JSON
 * @param status 草稿状态（DRAFT / APPROVED / REJECTED）
 * @param reviewedBy 审核人标识
 * @param reviewedAt 审核时间
 * @param createdAt 创建时间
 */
public record InterventionDraftResponse(
        Long id,
        Long patientId,
        Long diseaseId,
        String sourceRunId,
        String draftType,
        String contentJson,
        String citationsJson,
        String status,
        String reviewedBy,
        LocalDateTime reviewedAt,
        LocalDateTime createdAt
) {

    /**
     * 将干预草稿实体转换为响应 DTO。
     *
     * @param entity 干预草稿实体
     * @return 响应 DTO
     */
    public static InterventionDraftResponse from(InterventionDraft entity) {
        if (entity == null) {
            return null;
        }
        return new InterventionDraftResponse(
                entity.getId(),
                entity.getPatientId(),
                entity.getDiseaseId(),
                entity.getSourceRunId(),
                entity.getDraftType(),
                entity.getContentJson(),
                entity.getCitationsJson(),
                entity.getStatus(),
                entity.getReviewedBy(),
                entity.getReviewedAt(),
                entity.getCreatedAt()
        );
    }
}
