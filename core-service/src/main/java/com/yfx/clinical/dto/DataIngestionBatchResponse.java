package com.yfx.clinical.dto;

import com.yfx.clinical.entity.DataIngestionBatch;

import java.time.LocalDateTime;

/**
 * 数据接入治理批次台账响应数据传输对象。
 *
 * @param id 批次主键 ID
 * @param connectorId 关联连接器 ID
 * @param batchNo 唯一批次流水号
 * @param sourceFormat 源数据格式（CSV/JSON/PDF/TXT/DB_PULL/API_PULL/SYNTHETIC）
 * @param totalRecords 记录总数
 * @param autoCommitted 自动原子落库数
 * @param flaggedReview 转人工审核数
 * @param failedRecords 接入失败数
 * @param qualityScore 批次数据质量得分（0.0 ~ 100.0）
 * @param status 批次处理状态（RUNNING/COMPLETED/PARTIAL/FAILED）
 * @param errorMessage 异常错误信息
 * @param createdAt 批次创建时间
 * @param finishedAt 批次完成时间
 */
public record DataIngestionBatchResponse(
        Long id,
        Long connectorId,
        String batchNo,
        String sourceFormat,
        Integer totalRecords,
        Integer autoCommitted,
        Integer flaggedReview,
        Integer failedRecords,
        Double qualityScore,
        String status,
        String errorMessage,
        LocalDateTime createdAt,
        LocalDateTime finishedAt
) {

    /**
     * 将批次实体转换为响应 DTO。
     *
     * @param batch 批次实体
     * @return 批次响应 DTO
     */
    public static DataIngestionBatchResponse from(DataIngestionBatch batch) {
        if (batch == null) {
            return null;
        }
        return new DataIngestionBatchResponse(
                batch.getId(),
                batch.getConnectorId(),
                batch.getBatchNo(),
                batch.getSourceFormat(),
                batch.getTotalRecords(),
                batch.getAutoCommitted(),
                batch.getFlaggedReview(),
                batch.getFailedRecords(),
                batch.getQualityScore(),
                batch.getStatus(),
                batch.getErrorMessage(),
                batch.getCreatedAt(),
                batch.getFinishedAt()
        );
    }
}
