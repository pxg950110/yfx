package com.yfx.clinical.repository;

import com.yfx.clinical.entity.PatientEnrollment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 患者专病入组与筛查记录数据访问仓库。
 */
public interface PatientEnrollmentRepository extends JpaRepository<PatientEnrollment, Long> {

    /**
     * 根据患者 ID 与疾病模板 ID 查询唯一入组记录。
     *
     * @param patientId 患者 ID
     * @param diseaseId 疾病模板 ID
     * @return 入组记录 Optional 包装
     */
    Optional<PatientEnrollment> findByPatientIdAndDiseaseId(Long patientId, Long diseaseId);

    /**
     * 根据患者 ID 查询该患者所有专病入组记录。
     *
     * @param patientId 患者 ID
     * @return 患者入组记录列表
     */
    List<PatientEnrollment> findByPatientId(Long patientId);

    /**
     * 根据入组筛查状态查询记录列表（如 CANDIDATE 待确认、ACTIVE 已入组）。
     *
     * @param screeningStatus 筛查状态
     * @return 匹配状态的入组记录列表
     */
    List<PatientEnrollment> findByScreeningStatus(String screeningStatus);

    /**
     * 根据专病模板 ID 与入组筛查状态批量查询入组记录。
     *
     * @param diseaseId 专病模板 ID
     * @param screeningStatus 筛查状态（如 ACTIVE 已入组）
     * @return 匹配专病与状态的入组记录列表
     */
    List<PatientEnrollment> findByDiseaseIdAndScreeningStatus(Long diseaseId, String screeningStatus);
}
