package com.yfx.clinical.repository;

import com.yfx.clinical.entity.InterventionDraft;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 临床干预建议草稿数据访问仓库。
 */
public interface InterventionDraftRepository extends JpaRepository<InterventionDraft, Long> {

    /**
     * 根据患者 ID 查询所有干预建议草稿。
     *
     * @param patientId 患者 ID
     * @return 干预草稿列表
     */
    List<InterventionDraft> findByPatientId(Long patientId);

    /**
     * 根据患者 ID 和草稿审核状态查询干预建议列表。
     *
     * @param patientId 患者 ID
     * @param status 草稿状态（DRAFT / APPROVED / REJECTED）
     * @return 匹配状态的干预草稿列表
     */
    List<InterventionDraft> findByPatientIdAndStatus(Long patientId, String status);
}
