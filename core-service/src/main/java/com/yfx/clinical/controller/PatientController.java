package com.yfx.clinical.controller;

import com.yfx.clinical.dto.ConfirmEnrollmentRequest;
import com.yfx.clinical.dto.CreatePatientRequest;
import com.yfx.clinical.dto.EnrollPatientRequest;
import com.yfx.clinical.entity.PatientEnrollment;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.repository.PatientEnrollmentRepository;
import com.yfx.clinical.repository.PatientProfileRepository;
import com.yfx.clinical.service.PatientEnrollmentService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 患者档案与专病入组 REST 控制器。
 */
@RestController
@RequestMapping("/api/clinical/v1/patients")
public class PatientController {

    private final PatientProfileRepository profileRepo;
    private final PatientEnrollmentRepository enrollmentRepo;
    private final PatientEnrollmentService enrollmentService;

    /**
     * 构造患者档案与专病入组控制器。
     *
     * @param profileRepo 患者档案数据访问仓库
     * @param enrollmentRepo 入组记录数据访问仓库
     * @param enrollmentService 入组管理业务服务
     */
    public PatientController(
            PatientProfileRepository profileRepo,
            PatientEnrollmentRepository enrollmentRepo,
            PatientEnrollmentService enrollmentService) {
        this.profileRepo = profileRepo;
        this.enrollmentRepo = enrollmentRepo;
        this.enrollmentService = enrollmentService;
    }

    /**
     * 获取全院患者档案列表。
     *
     * @return 患者档案列表
     */
    @GetMapping
    public List<PatientProfile> listPatients() {
        return profileRepo.findAll();
    }

    /**
     * 创建或获取患者档案。
     *
     * @param req 经校验的患者档案创建请求
     * @return 患者档案实体
     */
    @PostMapping
    public PatientProfile createPatient(@Valid @RequestBody CreatePatientRequest req) {
        return enrollmentService.createPatient(
                req.patientNo(),
                req.name(),
                req.gender(),
                req.birthDate(),
                req.phoneMasked(),
                req.baselineJson()
        );
    }

    /**
     * 获取待确认的专病筛查候选人入组列表。
     *
     * @return 状态为 CANDIDATE 的专病入组候选记录列表
     */
    @GetMapping("/candidates")
    public List<PatientEnrollment> listCandidates() {
        return enrollmentRepo.findByScreeningStatus(PatientEnrollment.STATUS_CANDIDATE);
    }

    /**
     * 医生直接为患者办理专病入组。
     *
     * @param patientId 患者 ID
     * @param req 经校验的专病入组请求
     * @return 专病入组记录实体
     */
    @PostMapping("/{patientId}/enroll")
    public PatientEnrollment enroll(@PathVariable Long patientId, @Valid @RequestBody EnrollPatientRequest req) {
        return enrollmentService.enrollDirect(
                patientId,
                req.diseaseCode(),
                req.doctorId(),
                req.customTargetsJson()
        );
    }

    /**
     * 医生确认候选人入组并设定个性化控制目标。
     *
     * @param enrollmentId 入组记录 ID
     * @param req 确认入组请求（可选个性化控制目标）
     * @return 已激活入组记录实体
     */
    @PostMapping("/enrollments/{enrollmentId}/confirm")
    public PatientEnrollment confirm(
            @PathVariable Long enrollmentId,
            @RequestBody(required = false) ConfirmEnrollmentRequest req) {
        String customTargetsJson = (req == null) ? null : req.customTargetsJson();
        return enrollmentService.confirmEnrollment(enrollmentId, customTargetsJson);
    }
}
