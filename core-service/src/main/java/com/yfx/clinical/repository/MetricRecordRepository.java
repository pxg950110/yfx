package com.yfx.clinical.repository;

import com.yfx.clinical.entity.MetricRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 专病标准临床指标记录数据访问仓库。
 */
public interface MetricRecordRepository extends JpaRepository<MetricRecord, Long> {

    /**
     * 根据业务去重键查询指标记录。
     *
     * @param dedupKey 业务去重键
     * @return 匹配的指标记录 Optional 包装
     */
    Optional<MetricRecord> findByDedupKey(String dedupKey);

    /**
     * 根据患者 ID、专病 ID 及时间下限查询指标记录列表，按测量时间升序排序。
     *
     * @param patientId 患者 ID
     * @param diseaseId 专病模板 ID
     * @param after 测量时间下限
     * @return 按测量时间升序排列的指标记录列表
     */
    List<MetricRecord> findByPatientIdAndDiseaseIdAndMeasuredAtAfterOrderByMeasuredAtAsc(
            Long patientId, Long diseaseId, LocalDateTime after);

    /**
     * 根据患者 ID 查询所有指标记录，按测量时间降序排序。
     *
     * @param patientId 患者 ID
     * @return 匹配的指标记录列表
     */
    List<MetricRecord> findByPatientIdOrderByMeasuredAtDesc(Long patientId);

    /**
     * 根据患者 ID 查询最近 20 条指标记录，按测量时间降序排序。
     *
     * @param patientId 患者 ID
     * @return 匹配的最近至多 20 条指标记录列表
     */
    List<MetricRecord> findTop20ByPatientIdOrderByMeasuredAtDesc(Long patientId);

    /**
     * 根据患者 ID 集合、专病模板 ID 及指标唯一编码批量查询指标记录。
     *
     * @param patientIds 患者 ID 集合
     * @param diseaseId 专病模板 ID
     * @param metricCode 指标编码（如 hba1c）
     * @return 匹配的临床指标记录列表
     */
    List<MetricRecord> findByPatientIdInAndDiseaseIdAndMetricCode(
            Collection<Long> patientIds, Long diseaseId, String metricCode);

    /**
     * 统计指定患者的指标记录数量。
     *
     * @param patientId 患者 ID
     * @return 指标记录总数
     */
    long countByPatientId(Long patientId);

    /**
     * 按患者 ID 分组统计指标记录数量。
     *
     * @return [patientId, count] 数组列表
     */
    @Query("SELECT m.patientId, count(m) FROM MetricRecord m GROUP BY m.patientId")
    List<Object[]> countGroupByPatientId();
}
