package com.yfx.clinical.controller;

import com.yfx.clinical.dto.ConfirmEnrollmentRequest;
import com.yfx.clinical.dto.CreatePatientRequest;
import com.yfx.clinical.dto.EnrollPatientRequest;
import com.yfx.clinical.dto.PatientEnrollmentResponse;
import com.yfx.clinical.dto.PatientProfileResponse;
import com.yfx.clinical.entity.PatientEnrollment;
import com.yfx.clinical.entity.PatientProfile;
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

    private final PatientEnrollmentService enrollmentService;

    /**
     * 构造患者档案与专病入组控制器。
     *
     * @param enrollmentService 入组管理业务服务
     */
    public PatientController(PatientEnrollmentService enrollmentService) {
        this.enrollmentService = enrollmentService;
    }

    /**
     * 获取全院患者档案列表。
     *
     * @return 患者档案响应列表
     */
    @GetMapping
    public List<PatientProfileResponse> listPatients() {
        return enrollmentService.listAllPatients()
                .stream()
                .map(PatientProfileResponse::from)
                .toList();
    }

    /**
     * 创建或获取患者档案。
     *
     * @param req 经校验的患者档案创建请求
     * @return 患者档案响应 DTO
     */
    @PostMapping
    public PatientProfileResponse createPatient(@Valid @RequestBody CreatePatientRequest req) {
        PatientProfile profile = enrollmentService.createPatient(
                req.patientNo(),
                req.name(),
                req.gender(),
                req.birthDate(),
                req.phoneMasked(),
                req.baselineJson()
        );
        return PatientProfileResponse.from(profile);
    }

    /**
     * 获取待确认的专病筛查候选人入组列表。
     *
     * @return 状态为 CANDIDATE 的专病入组候选响应列表
     */
    @GetMapping("/candidates")
    public List<PatientEnrollmentResponse> listCandidates() {
        return enrollmentService.listCandidates()
                .stream()
                .map(PatientEnrollmentResponse::from)
                .toList();
    }

    /**
     * 医生直接为患者办理专病入组。
     *
     * @param patientId 患者 ID
     * @param req 经校验的专病入组请求
     * @return 专病入组响应 DTO
     */
    @PostMapping("/{patientId}/enroll")
    public PatientEnrollmentResponse enroll(
            @PathVariable Long patientId,
            @Valid @RequestBody EnrollPatientRequest req) {
        PatientEnrollment enrollment = enrollmentService.enrollDirect(
                patientId,
                req.diseaseCode(),
                req.doctorId(),
                req.customTargetsJson()
        );
        return PatientEnrollmentResponse.from(enrollment);
    }

    /**
     * 医生确认候选人入组并设定个性化控制目标。
     *
     * @param enrollmentId 入组记录 ID
     * @param req 确认入组请求（可选个性化控制目标）
     * @return 已激活入组响应 DTO
     */
    @PostMapping("/enrollments/{enrollmentId}/confirm")
    public PatientEnrollmentResponse confirm(
            @PathVariable Long enrollmentId,
            @RequestBody(required = false) ConfirmEnrollmentRequest req) {
        String customTargetsJson = (req == null) ? null : req.customTargetsJson();
        PatientEnrollment enrollment = enrollmentService.confirmEnrollment(enrollmentId, customTargetsJson);
        return PatientEnrollmentResponse.from(enrollment);
    }

    /**
     * 获取指定患者的所有专病入组记录。
     *
     * @param patientId 患者 ID
     * @return 该患者专病入组响应列表
     */
    @GetMapping("/{patientId}/enrollments")
    public List<PatientEnrollmentResponse> listPatientEnrollments(@PathVariable Long patientId) {
        return enrollmentService.listPatientEnrollments(patientId)
                .stream()
                .map(PatientEnrollmentResponse::from)
                .toList();
    }
}
