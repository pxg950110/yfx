package com.yfx.clinical.repository;

import com.yfx.clinical.entity.PatientProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 患者基础档案数据访问仓库。
 */
public interface PatientProfileRepository extends JpaRepository<PatientProfile, Long> {

    /**
     * 根据院内唯一患者编号查询患者档案。
     *
     * @param patientNo 患者编号
     * @return 患者档案 Optional 包装
     */
    Optional<PatientProfile> findByPatientNo(String patientNo);

    /**
     * 根据脱敏虚拟患者标识查询患者档案。
     *
     * @param patientPseudoId 虚拟患者标识
     * @return 患者档案 Optional 包装
     */
    Optional<PatientProfile> findByPatientPseudoId(String patientPseudoId);
}
