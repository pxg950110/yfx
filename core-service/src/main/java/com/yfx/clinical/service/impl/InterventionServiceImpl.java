package com.yfx.clinical.service.impl;

import com.yfx.clinical.dto.CreateDraftRequest;
import com.yfx.clinical.dto.InterventionDraftResponse;
import com.yfx.clinical.dto.InterventionReviewRequest;
import com.yfx.clinical.entity.DiseaseTemplate;
import com.yfx.clinical.entity.InterventionDraft;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.repository.DiseaseTemplateRepository;
import com.yfx.clinical.repository.InterventionDraftRepository;
import com.yfx.clinical.repository.PatientProfileRepository;
import com.yfx.clinical.service.InterventionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 专病临床干预建议方案与草稿管理服务实现类。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class InterventionServiceImpl implements InterventionService {

    private static final Logger log = LoggerFactory.getLogger(InterventionServiceImpl.class);

    private static final String ROLE_PATIENT = "PATIENT";
    private static final String DEFAULT_CITATIONS_JSON = "[]";

    private final InterventionDraftRepository draftRepository;
    private final PatientProfileRepository profileRepository;
    private final DiseaseTemplateRepository diseaseRepository;

    /**
     * 构造函数，注入所需数据访问仓库。
     *
     * @param draftRepository 干预草稿数据仓库
     * @param profileRepository 患者档案数据仓库
     * @param diseaseRepository 专病模板数据仓库
     */
    public InterventionServiceImpl(InterventionDraftRepository draftRepository,
                                   PatientProfileRepository profileRepository,
                                   DiseaseTemplateRepository diseaseRepository) {
        this.draftRepository = draftRepository;
        this.profileRepository = profileRepository;
        this.diseaseRepository = diseaseRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<InterventionDraftResponse> listDraftsByPatient(Long patientId, String status, String actorRole, String actorId) {
        if (patientId == null) {
            return Collections.emptyList();
        }

        // 当访问者为患者时，校验操作人身份归属，强制只允许查看已审核通过（APPROVED）的干预建议，绝对不可暴露待审核草稿（DRAFT）
        if (ROLE_PATIENT.equalsIgnoreCase(actorRole)) {
            if (actorId == null || !Objects.equals(String.valueOf(patientId), actorId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权访问其他患者的干预记录");
            }
            if (status == null || InterventionDraft.STATUS_APPROVED.equalsIgnoreCase(status)) {
                return draftRepository.findByPatientIdAndStatus(patientId, InterventionDraft.STATUS_APPROVED)
                        .stream()
                        .map(InterventionDraftResponse::from)
                        .toList();
            }
            // 若患者主动查询非 APPROVED 状态（如 DRAFT / REJECTED），返回空列表确保数据隔离
            return Collections.emptyList();
        }

        if (status != null && !status.isBlank()) {
            return draftRepository.findByPatientIdAndStatus(patientId, status)
                    .stream()
                    .map(InterventionDraftResponse::from)
                    .toList();
        }

        return draftRepository.findByPatientId(patientId)
                .stream()
                .map(InterventionDraftResponse::from)
                .toList();
    }

    @Override
    public InterventionDraftResponse reviewDraft(Long draftId, InterventionReviewRequest request) {
        if (draftId == null) {
            throw new IllegalArgumentException("草稿 ID 不能为空");
        }
        if (request == null) {
            throw new IllegalArgumentException("审核请求参数不能为空");
        }

        InterventionDraft draft = draftRepository.findById(draftId)
                .orElseThrow(() -> new IllegalArgumentException("Draft not found: " + draftId));

        if (request.contentJson() != null) {
            draft.setContentJson(request.contentJson());
        }

        String targetStatus = Boolean.TRUE.equals(request.approved())
                ? InterventionDraft.STATUS_APPROVED
                : InterventionDraft.STATUS_REJECTED;
        draft.setStatus(targetStatus);
        draft.setReviewedBy(request.doctorId());
        draft.setReviewedAt(LocalDateTime.now());

        InterventionDraft saved = draftRepository.save(draft);
        log.info("干预建议草稿审核完成，draftId={}, status={}, doctorId={}", draftId, targetStatus, request.doctorId());
        return InterventionDraftResponse.from(saved);
    }

    @Override
    public InterventionDraftResponse createDraft(CreateDraftRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("创建草稿请求参数不能为空");
        }

        PatientProfile patient = profileRepository.findByPatientPseudoId(request.patientPseudoId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "患者档案不存在: " + request.patientPseudoId()));
        DiseaseTemplate disease = diseaseRepository.findByCode(request.diseaseCode())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "专病模板不存在: " + request.diseaseCode()));

        InterventionDraft draft = new InterventionDraft();
        draft.setPatientId(patient.getId());
        draft.setDiseaseId(disease.getId());
        draft.setSourceRunId(request.sourceRunId());
        draft.setDraftType(request.draftType());
        draft.setContentJson(request.contentJson());
        draft.setCitationsJson(request.citationsJson() == null || request.citationsJson().isBlank()
                ? DEFAULT_CITATIONS_JSON
                : request.citationsJson());
        draft.setStatus(InterventionDraft.STATUS_DRAFT);

        InterventionDraft saved = draftRepository.save(draft);
        log.info("新建临床干预建议草稿成功，id={}, patientId={}, diseaseCode={}", saved.getId(), patient.getId(), request.diseaseCode());
        return InterventionDraftResponse.from(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public InterventionDraftResponse getDraftById(Long draftId) {
        if (draftId == null) {
            return null;
        }
        return draftRepository.findById(draftId)
                .map(InterventionDraftResponse::from)
                .orElse(null);
    }
}
