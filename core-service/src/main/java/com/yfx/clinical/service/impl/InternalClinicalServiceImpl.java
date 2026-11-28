package com.yfx.clinical.service.impl;

import com.yfx.clinical.dto.AlertEventResponse;
import com.yfx.clinical.dto.CommitEnrichmentRequest;
import com.yfx.clinical.dto.CreateDraftRequest;
import com.yfx.clinical.dto.DeidentifiedPatientSummaryResponse;
import com.yfx.clinical.dto.DiseaseFeatureSnapshotResponse;
import com.yfx.clinical.dto.EnrichmentReviewItemResponse;
import com.yfx.clinical.dto.FlagEnrichmentRequest;
import com.yfx.clinical.dto.InterventionDraftResponse;
import com.yfx.clinical.dto.MetricRecordResponse;
import com.yfx.clinical.dto.RawClinicalEventResponse;
import com.yfx.clinical.entity.DiseaseTemplate;
import com.yfx.clinical.entity.EnrichmentReviewItem;
import com.yfx.clinical.entity.InternalAccessAudit;
import com.yfx.clinical.entity.InterventionDraft;
import com.yfx.clinical.entity.MetricRecord;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.repository.AlertEventRepository;
import com.yfx.clinical.repository.DiseaseFeatureSnapshotRepository;
import com.yfx.clinical.repository.DiseaseTemplateRepository;
import com.yfx.clinical.repository.InternalAccessAuditRepository;
import com.yfx.clinical.repository.InterventionDraftRepository;
import com.yfx.clinical.repository.MetricRecordRepository;
import com.yfx.clinical.repository.PatientProfileRepository;
import com.yfx.clinical.repository.RawClinicalEventRepository;
import com.yfx.clinical.service.InternalClinicalService;
import com.yfx.clinical.service.MetricIngestionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.List;
import java.util.Objects;

/**
 * 内部脱敏临床数据安全网关服务实现类。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class InternalClinicalServiceImpl implements InternalClinicalService {

    private static final Logger log = LoggerFactory.getLogger(InternalClinicalServiceImpl.class);

    private static final String ROLE_PATIENT = "PATIENT";
    private static final String ROLE_DOCTOR = "DOCTOR";
    private static final String ROLE_SYSTEM = "SYSTEM";
    private static final String ROLE_RESEARCHER = "RESEARCHER";

    private static final String STATUS_RECEIVED = "RECEIVED";
    private static final String STATUS_PENDING = "PENDING";

    private static final String DEFAULT_CITATIONS_JSON = "[]";
    private static final String DEFAULT_TAGS_JSON = "[]";
    private static final String DEFAULT_CONTEXT_JSON = "{}";
    private static final String DEFAULT_SOURCE_SYSTEM = "MANUAL";
    private static final String DEFAULT_SOURCE = "ENRICHMENT";
    private static final String DEFAULT_PROCESSED_BY = "AGENT";

    private static final int RECENT_METRICS_LIMIT = 20;
    private static final int AGE_BUCKET_SIZE = 10;
    private static final int AGE_BUCKET_OFFSET = 9;

    private final String expectedToken;
    private final PatientProfileRepository profileRepository;
    private final DiseaseTemplateRepository diseaseRepository;
    private final MetricRecordRepository metricRepository;
    private final DiseaseFeatureSnapshotRepository snapshotRepository;
    private final AlertEventRepository alertRepository;
    private final InterventionDraftRepository draftRepository;
    private final RawClinicalEventRepository rawRepository;
    private final MetricIngestionService ingestionService;
    private final InternalAccessAuditRepository auditRepository;

    /**
     * 全参构造函数，注入全部协作组件与系统配置。
     *
     * @param expectedToken 配置的内部服务调用访问令牌
     * @param profileRepository 患者档案仓库
     * @param diseaseRepository 专病模板仓库
     * @param metricRepository 临床指标仓库
     * @param snapshotRepository 专病特征快照仓库
     * @param alertRepository 预警事件仓库
     * @param draftRepository 干预草稿仓库
     * @param rawRepository 原始事件仓库
     * @param ingestionService 指标入库核心业务服务
     * @param auditRepository 访问审计日志仓库
     */
    public InternalClinicalServiceImpl(
            @Value("${yfx.internal.service-token}") String expectedToken,
            PatientProfileRepository profileRepository,
            DiseaseTemplateRepository diseaseRepository,
            MetricRecordRepository metricRepository,
            DiseaseFeatureSnapshotRepository snapshotRepository,
            AlertEventRepository alertRepository,
            InterventionDraftRepository draftRepository,
            RawClinicalEventRepository rawRepository,
            MetricIngestionService ingestionService,
            InternalAccessAuditRepository auditRepository) {
        this.expectedToken = expectedToken;
        this.profileRepository = profileRepository;
        this.diseaseRepository = diseaseRepository;
        this.metricRepository = metricRepository;
        this.snapshotRepository = snapshotRepository;
        this.alertRepository = alertRepository;
        this.draftRepository = draftRepository;
        this.rawRepository = rawRepository;
        this.ingestionService = ingestionService;
        this.auditRepository = auditRepository;
    }

    private void verifyAuth(String token, String role, String actorId, String endpoint, Long targetPatientId) {
        if (token == null || !Objects.equals(expectedToken, token)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service token");
        }
        if (role == null || actorId == null || role.isBlank() || actorId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Missing actor context");
        }
        if (ROLE_PATIENT.equals(role) && targetPatientId != null && !Objects.equals(String.valueOf(targetPatientId), actorId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cross-patient access denied");
        }
        InternalAccessAudit audit = new InternalAccessAudit(role, actorId, endpoint, targetPatientId);
        auditRepository.save(audit);
    }

    @Override
    @Transactional(readOnly = true)
    public DeidentifiedPatientSummaryResponse getDeidentifiedSummary(String pseudoId, String token, String role, String actorId) {
        if (token == null || !Objects.equals(expectedToken, token)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service token");
        }
        if (role == null || actorId == null || role.isBlank() || actorId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Missing actor context");
        }
        if (ROLE_RESEARCHER.equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Researcher cannot read clinical summary");
        }

        PatientProfile patient = profileRepository.findByPatientPseudoId(pseudoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found: " + pseudoId));

        if (ROLE_PATIENT.equals(role) && !Objects.equals(String.valueOf(patient.getId()), actorId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cross-patient access denied");
        }

        InternalAccessAudit audit = new InternalAccessAudit(role, actorId, "/internal/v1/patients/" + pseudoId + "/summary", patient.getId());
        auditRepository.save(audit);

        int age = Period.between(patient.getBirthDate(), LocalDate.now()).getYears();
        int bucketStart = (age / AGE_BUCKET_SIZE) * AGE_BUCKET_SIZE;
        String ageGroup = bucketStart + "-" + (bucketStart + AGE_BUCKET_OFFSET);

        List<DiseaseFeatureSnapshotResponse> snapshots = snapshotRepository.findByPatientId(patient.getId())
                .stream()
                .map(DiseaseFeatureSnapshotResponse::from)
                .toList();

        List<MetricRecordResponse> recentMetrics = metricRepository.findByPatientIdOrderByMeasuredAtDesc(patient.getId())
                .stream()
                .limit(RECENT_METRICS_LIMIT)
                .map(MetricRecordResponse::from)
                .toList();

        List<AlertEventResponse> pendingAlerts = alertRepository.findByPatientIdAndStatus(patient.getId(), STATUS_PENDING)
                .stream()
                .map(AlertEventResponse::from)
                .toList();

        return new DeidentifiedPatientSummaryResponse(
                patient.getPatientPseudoId(),
                patient.getGender(),
                ageGroup,
                patient.getBaselineJson(),
                snapshots,
                recentMetrics,
                pendingAlerts
        );
    }

    @Override
    public InterventionDraftResponse createDraft(CreateDraftRequest request, String token, String role, String actorId) {
        verifyAuth(token, role, actorId, "/internal/v1/interventions/drafts", null);
        if (!ROLE_DOCTOR.equals(role) && !ROLE_SYSTEM.equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only DOCTOR or SYSTEM can create drafts");
        }

        PatientProfile patient = profileRepository.findByPatientPseudoId(request.patientPseudoId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found: " + request.patientPseudoId()));
        DiseaseTemplate disease = diseaseRepository.findByCode(request.diseaseCode())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Disease not found: " + request.diseaseCode()));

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
        log.info("内部网关创建干预草稿成功，id={}, patientId={}, diseaseCode={}", saved.getId(), patient.getId(), request.diseaseCode());
        return InterventionDraftResponse.from(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RawClinicalEventResponse> listPendingRawEvents(String token, String role, String actorId) {
        verifyAuth(token, role, actorId, "/internal/v1/raw-events/pending", null);
        return rawRepository.findByProcessStatus(STATUS_RECEIVED)
                .stream()
                .map(RawClinicalEventResponse::from)
                .toList();
    }

    @Override
    public MetricRecordResponse commitEnrichment(CommitEnrichmentRequest request, String token, String role, String actorId) {
        verifyAuth(token, role, actorId, "/internal/v1/enrichment/commit", request.patientId());

        MetricRecord record = ingestionService.commitEnrichedMetric(
                request.patientId(),
                request.diseaseCode(),
                request.rawEventId(),
                request.sourceSystem() != null ? request.sourceSystem() : DEFAULT_SOURCE_SYSTEM,
                request.externalCode(),
                request.sourceUnit(),
                request.value(),
                request.measuredAt() == null ? LocalDateTime.now() : request.measuredAt(),
                DEFAULT_SOURCE,
                DEFAULT_PROCESSED_BY,
                request.contextTagsJson() != null ? request.contextTagsJson() : DEFAULT_CONTEXT_JSON
        );
        return MetricRecordResponse.from(record);
    }

    @Override
    public EnrichmentReviewItemResponse flagEnrichment(FlagEnrichmentRequest request, String token, String role, String actorId) {
        verifyAuth(token, role, actorId, "/internal/v1/enrichment/flag", request.patientId());

        EnrichmentReviewItem item = ingestionService.flagForReview(
                request.rawEventId(),
                request.patientId(),
                request.diseaseCode(),
                request.proposedPayloadJson(),
                request.inferredTagsJson() != null ? request.inferredTagsJson() : DEFAULT_TAGS_JSON,
                request.confidence(),
                request.evidenceExcerpt()
        );
        return EnrichmentReviewItemResponse.from(item);
    }
}
