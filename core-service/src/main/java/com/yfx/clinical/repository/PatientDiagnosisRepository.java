package com.yfx.clinical.repository;

import com.yfx.clinical.entity.PatientDiagnosis;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/**
 * 患者诊断记录数据访问仓库。
 */
public interface PatientDiagnosisRepository extends JpaRepository<PatientDiagnosis, Long> {

    /**
     * 根据患者 ID 查询所有诊断记录，按确诊时间倒序排列。
     *
     * @param patientId 患者 ID
     * @return 诊断记录列表
     */
    List<PatientDiagnosis> findByPatientIdOrderByDiagnosedAtDesc(Long patientId);

    /**
     * 根据患者 ID 与 ICD-10 编码查询已有诊断记录。
     *
     * @param patientId 患者 ID
     * @param icd10Code ICD-10 编码
     * @return 诊断记录 Optional
     */
    Optional<PatientDiagnosis> findByPatientIdAndIcd10Code(Long patientId, String icd10Code);

    /**
     * 检查患者指定原始事件的诊断记录是否存在。
     *
     * @param patientId 患者 ID
     * @param rawEventId 原始事件 ID
     * @return 是否存在
     */
    boolean existsByPatientIdAndRawEventId(Long patientId, Long rawEventId);

    /**
     * 检查患者指定原始事件及 ICD-10 编码的诊断记录是否存在。
     *
     * @param patientId 患者 ID
     * @param rawEventId 原始事件 ID
     * @param icd10Code ICD-10 编码
     * @return 是否存在
     */
    boolean existsByPatientIdAndRawEventIdAndIcd10Code(Long patientId, Long rawEventId, String icd10Code);

    /**
     * 检查患者指定就诊及 ICD-10 编码的诊断记录是否存在。
     *
     * @param patientId 患者 ID
     * @param encounterId 就诊 ID
     * @param icd10Code ICD-10 编码
     * @return 是否存在
     */
    boolean existsByPatientIdAndEncounterIdAndIcd10Code(Long patientId, Long encounterId, String icd10Code);

    /**
     * 检查患者指定 ICD-10 编码的诊断记录是否存在。
     *
     * @param patientId 患者 ID
     * @param icd10Code ICD-10 编码
     * @return 是否存在
     */
    boolean existsByPatientIdAndIcd10Code(Long patientId, String icd10Code);

    /**
     * 统计指定患者的诊断记录数量。
     *
     * @param patientId 患者 ID
     * @return 诊断总数
     */
    long countByPatientId(Long patientId);

    /**
     * 按患者 ID 分组统计诊断记录数量。
     *
     * @return [patientId, count] 数组列表
     */
    @Query("SELECT d.patientId, count(d) FROM PatientDiagnosis d GROUP BY d.patientId")
    List<Object[]> countGroupByPatientId();
}
