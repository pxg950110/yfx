package com.yfx.clinical.repository;

import com.yfx.clinical.entity.ClinicalDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/**
 * 临床病历文书数据访问仓库。
 */
public interface ClinicalDocumentRepository extends JpaRepository<ClinicalDocument, Long> {

    /**
     * 根据患者 ID 查询所有病历文书，按书写时间倒序排列。
     *
     * @param patientId 患者 ID
     * @return 文书列表
     */
    List<ClinicalDocument> findByPatientIdOrderByAuthoredAtDesc(Long patientId);

    /**
     * 统计指定患者的病历文书数量。
     *
     * @param patientId 患者 ID
     * @return 文书记录总数
     */
    long countByPatientId(Long patientId);

    /**
     * 按患者 ID 分组统计病历文书数量。
     *
     * @return [patientId, count] 数组列表
     */
    @Query("SELECT d.patientId, count(d) FROM ClinicalDocument d GROUP BY d.patientId")
    List<Object[]> countGroupByPatientId();
}
