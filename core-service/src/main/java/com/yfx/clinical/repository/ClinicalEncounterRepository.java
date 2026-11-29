package com.yfx.clinical.repository;

import com.yfx.clinical.entity.ClinicalEncounter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/**
 * 临床就诊记录数据访问仓库。
 */
public interface ClinicalEncounterRepository extends JpaRepository<ClinicalEncounter, Long> {

    /**
     * 根据患者 ID 和就诊流水号唯一查询就诊记录。
     *
     * @param patientId 患者 ID
     * @param encounterNo 就诊流水号
     * @return 就诊记录 Optional 包装
     */
    Optional<ClinicalEncounter> findByPatientIdAndEncounterNo(Long patientId, String encounterNo);

    /**
     * 根据患者 ID 查询所有就诊记录，按就诊时间倒序排列。
     *
     * @param patientId 患者 ID
     * @return 就诊记录列表
     */
    List<ClinicalEncounter> findByPatientIdOrderByVisitAtDesc(Long patientId);

    /**
     * 统计指定患者的就诊记录数量。
     *
     * @param patientId 患者 ID
     * @return 就诊记录总数
     */
    long countByPatientId(Long patientId);

    /**
     * 按患者 ID 分组统计就诊记录数量（避免 N+1 全库扫描）。
     *
     * @return [patientId, count] 数组列表
     */
    @Query("SELECT e.patientId, count(e) FROM ClinicalEncounter e GROUP BY e.patientId")
    List<Object[]> countGroupByPatientId();
}
