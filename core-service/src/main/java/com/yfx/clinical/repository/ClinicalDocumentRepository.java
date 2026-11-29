package com.yfx.clinical.repository;

import com.yfx.clinical.entity.ClinicalDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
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
     * 检查患者指定原始事件的病历文书是否存在。
     *
     * @param patientId 患者 ID
     * @param rawEventId 原始事件 ID
     * @return 是否存在
     */
    boolean existsByPatientIdAndRawEventId(Long patientId, Long rawEventId);

    /**
     * 检查患者指定原始事件及标题的病历文书是否存在。
     *
     * @param patientId 患者 ID
     * @param rawEventId 原始事件 ID
     * @param title 文书标题
     * @return 是否存在
     */
    boolean existsByPatientIdAndRawEventIdAndTitle(Long patientId, Long rawEventId, String title);

    /**
     * 检查患者指定就诊及标题的病历文书是否存在。
     *
     * @param patientId 患者 ID
     * @param encounterId 就诊 ID
     * @param title 文书标题
     * @return 是否存在
     */
    boolean existsByPatientIdAndEncounterIdAndTitle(Long patientId, Long encounterId, String title);

    /**
     * 检查患者指定标题及书写时间的病历文书是否存在。
     *
     * @param patientId 患者 ID
     * @param title 文书标题
     * @param authoredAt 书写时间
     * @return 是否存在
     */
    boolean existsByPatientIdAndTitleAndAuthoredAt(Long patientId, String title, LocalDateTime authoredAt);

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
