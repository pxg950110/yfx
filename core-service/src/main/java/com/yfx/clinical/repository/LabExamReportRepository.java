package com.yfx.clinical.repository;

import com.yfx.clinical.entity.LabExamReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/**
 * 检验检查报告数据访问仓库。
 */
public interface LabExamReportRepository extends JpaRepository<LabExamReport, Long> {

    /**
     * 根据患者 ID 查询所有检验检查报告，按出具时间倒序排列。
     *
     * @param patientId 患者 ID
     * @return 报告列表
     */
    List<LabExamReport> findByPatientIdOrderByReportedAtDesc(Long patientId);

    /**
     * 根据患者 ID 查询最近 20 条检验检查报告，按出具时间倒序排列。
     *
     * @param patientId 患者 ID
     * @return 最近报告列表
     */
    List<LabExamReport> findTop20ByPatientIdOrderByReportedAtDesc(Long patientId);

    /**
     * 统计指定患者的检验检查报告数量。
     *
     * @param patientId 患者 ID
     * @return 报告记录总数
     */
    long countByPatientId(Long patientId);

    /**
     * 按患者 ID 分组统计检验检查报告记录数量。
     *
     * @return [patientId, count] 数组列表
     */
    @Query("SELECT r.patientId, count(r) FROM LabExamReport r GROUP BY r.patientId")
    List<Object[]> countGroupByPatientId();
}
