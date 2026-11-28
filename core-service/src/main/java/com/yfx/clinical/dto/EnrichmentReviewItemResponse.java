package com.yfx.clinical.dto;

import com.yfx.clinical.entity.EnrichmentReviewItem;

import java.time.LocalDateTime;

/**
 * 结构化解析待人工审核条目响应数据传输对象。
 *
 * @param id 审核条目主键 ID
 * @param rawEventId 关联的原始事件 ID
 * @param patientId 关联的患者主键 ID
 * @param diseaseCode 专病编码
 * @param proposedPayloadJson 推荐提取的结构化载荷 JSON
 * @param inferredTagsJson 提取标签列表 JSON
 * @param confidence 置信度
 * @param evidenceExcerpt 提取依据原文摘录
 * @param reviewStatus 审核状态
 * @param reviewedBy 审核人标识
 * @param reviewedAt 审核时间
 * @param createdAt 条目创建时间
 */
public record EnrichmentReviewItemResponse(
        Long id,
        Long rawEventId,
        Long patientId,
        String diseaseCode,
        String proposedPayloadJson,
        String inferredTagsJson,
        Double confidence,
        String evidenceExcerpt,
        String reviewStatus,
        String reviewedBy,
        LocalDateTime reviewedAt,
        LocalDateTime createdAt
) {

    /**
     * 将审核条目实体转换为响应 DTO。
     *
     * @param entity 审核条目实体
     * @return 响应 DTO
     */
    public static EnrichmentReviewItemResponse from(EnrichmentReviewItem entity) {
        if (entity == null) {
            return null;
        }
        return new EnrichmentReviewItemResponse(
                entity.getId(),
                entity.getRawEventId(),
                entity.getPatientId(),
                entity.getDiseaseCode(),
                entity.getProposedPayloadJson(),
                entity.getInferredTagsJson(),
                entity.getConfidence(),
                entity.getEvidenceExcerpt(),
                entity.getReviewStatus(),
                entity.getReviewedBy(),
                entity.getReviewedAt(),
                entity.getCreatedAt()
        );
    }
}
