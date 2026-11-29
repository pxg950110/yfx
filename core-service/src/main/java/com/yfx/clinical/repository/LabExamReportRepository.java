package com.yfx.clinical.repository;

import com.yfx.clinical.entity.LabExamReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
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
     * 检查患者指定原始事件的检验检查报告是否存在。
     *
     * @param patientId 患者 ID
     * @param rawEventId 原始事件 ID
     * @return 是否存在
     */
    boolean existsByPatientIdAndRawEventId(Long patientId, Long rawEventId);

    /**
     * 检查患者指定原始事件及报告名称的检验检查报告是否存在。
     *
     * @param patientId 患者 ID
     * @param rawEventId 原始事件 ID
     * @param reportName 报告名称
     * @return 是否存在
     */
    boolean existsByPatientIdAndRawEventIdAndReportName(Long patientId, Long rawEventId, String reportName);

    /**
     * 检查患者指定就诊、报告名称及出具时间的报告是否存在。
     *
     * @param patientId 患者 ID
     * @param encounterId 就诊 ID
     * @param reportName 报告名称
     * @param reportedAt 出具时间
     * @return 是否存在
     */
    boolean existsByPatientIdAndEncounterIdAndReportNameAndReportedAt(Long patientId, Long encounterId, String reportName, LocalDateTime reportedAt);

    /**
     * 检查患者指定报告名称及出具时间的报告是否存在。
     *
     * @param patientId 患者 ID
     * @param reportName 报告名称
     * @param reportedAt 出具时间
     * @return 是否存在
     */
    boolean existsByPatientIdAndReportNameAndReportedAt(Long patientId, String reportName, LocalDateTime reportedAt);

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
