package com.yfx.clinical.repository;

import com.yfx.clinical.entity.ResearchCrfRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 临床科研 CRF（病例报告表）数据记录仓库。
 */
public interface ResearchCrfRecordRepository extends JpaRepository<ResearchCrfRecord, Long> {

    /**
     * 根据科研项目 ID 查询该项目下所有 CRF 填报记录。
     *
     * @param projectId 科研项目 ID
     * @return CRF 记录列表
     */
    List<ResearchCrfRecord> findByProjectId(Long projectId);

    /**
     * 根据科研项目 ID、受试者 ID 及访视编码查询唯一 CRF 填报记录。
     *
     * @param projectId 科研项目 ID
     * @param subjectId 受试者主键 ID
     * @param visitCode 访视编码（如 BASELINE）
     * @return 匹配的 CRF 记录 Optional 包装
     */
    Optional<ResearchCrfRecord> findByProjectIdAndSubjectIdAndVisitCode(Long projectId, Long subjectId, String visitCode);
}
