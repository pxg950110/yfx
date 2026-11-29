package com.yfx.clinical.service;

import com.yfx.clinical.entity.PatientEnrollment;
import com.yfx.clinical.entity.PatientProfile;

import java.time.LocalDate;
import java.util.List;

/**
 * 患者档案与专病入组管理服务接口。
 */
public interface PatientEnrollmentService {

    /**
     * 创建或获取患者档案。若患者编号已存在则返回已有档案，否则创建新档案并生成脱敏虚拟编号。
     *
     * @param patientNo 院内唯一患者编号
     * @param name 患者真实姓名
     * @param gender 性别
     * @param birthDate 出生日期
     * @param phoneMasked 脱敏手机号
     * @param baselineJson 基线指标 JSON
     * @return 患者档案实体
     */
    PatientProfile createPatient(String patientNo, String name, String gender, LocalDate birthDate,
                                 String phoneMasked, String baselineJson);

    /**
     * 根据 ICD-10 诊断编码自动筛查专病候选入组记录。
     *
     * @param patientId 患者 ID
     * @param icd10Code 诊断 ICD-10 编码（如 E11.9）
     * @param doctorId 经治医生标识
     * @return 本次新生成的候选入组记录列表
     */
    List<PatientEnrollment> screenCandidateByIcd10(Long patientId, String icd10Code, String doctorId);

    /**
     * 医生直接为患者办理专病入组（状态置为 ACTIVE）。
     *
     * @param patientId 患者 ID
     * @param diseaseCode 疾病模板唯一编码（如 T2DM、HTN）
     * @param doctorId 经治医生标识
     * @param customTargetsJson 个性化控制目标 JSON
     * @return 患者专病入组实体
     */
    PatientEnrollment enrollDirect(Long patientId, String diseaseCode, String doctorId, String customTargetsJson);

    /**
     * 获取全院患者基础档案列表。
     *
     * @return 患者档案列表
     */
    List<PatientProfile> listAllPatients();

    /**
     * 获取待医生确认的专病候选入组记录列表。
     *
     * @return 候选入组记录列表
     */
    List<PatientEnrollment> listCandidates();

    /**
     * 医生确认候选入组记录为正式纳管状态（ACTIVE），并可覆盖设定个性化控制目标。
     *
     * @param enrollmentId 入组记录 ID
     * @param customTargetsJson 个性化控制目标 JSON（为空时保留原目标）
     * @return 已更新的专病入组实体
     */
    PatientEnrollment confirmEnrollment(Long enrollmentId, String customTargetsJson);

    /**
     * 获取指定患者的所有专病入组记录。
     *
     * @param patientId 患者 ID
     * @return 患者专病入组实体列表
     */
    List<PatientEnrollment> listPatientEnrollments(Long patientId);
}
