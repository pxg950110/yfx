package com.yfx.clinical.repository;

import com.yfx.clinical.entity.EnrichmentReviewItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 结构化解析人工审核队列数据访问仓库。
 */
public interface EnrichmentReviewRepository extends JpaRepository<EnrichmentReviewItem, Long> {

    /**
     * 根据审核状态查询审核条目列表。
     *
     * @param reviewStatus 审核状态（PENDING / ACCEPTED / REJECTED）
     * @return 匹配状态的审核条目列表
     */
    List<EnrichmentReviewItem> findByReviewStatus(String reviewStatus);

    /**
     * 根据患者 ID 查询审核条目列表。
     *
     * @param patientId 患者主键 ID
     * @return 关联该患者的审核条目列表
     */
    List<EnrichmentReviewItem> findByPatientId(Long patientId);
}
