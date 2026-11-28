package com.yfx.clinical.repository;

import com.yfx.clinical.entity.ResearchSubject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 临床科研入组受试者数据访问仓库。
 */
public interface ResearchSubjectRepository extends JpaRepository<ResearchSubject, Long> {

    /**
     * 根据科研项目 ID 查询该项目下所有受试者。
     *
     * @param projectId 科研项目 ID
     * @return 受试者列表
     */
    List<ResearchSubject> findByProjectId(Long projectId);

    /**
     * 根据科研项目 ID 与院内患者 ID 查询唯一受试者记录。
     *
     * @param projectId 科研项目 ID
     * @param patientId 院内患者 ID
     * @return 匹配的受试者 Optional 包装
     */
    Optional<ResearchSubject> findByProjectIdAndPatientId(Long projectId, Long patientId);

    /**
     * 根据科研项目 ID 与受试者脱敏编号查询受试者记录。
     *
     * @param projectId 科研项目 ID
     * @param subjectCode 受试者脱敏编号（如 SUBJ-0001）
     * @return 匹配的受试者 Optional 包装
     */
    Optional<ResearchSubject> findByProjectIdAndSubjectCode(Long projectId, String subjectCode);
}
