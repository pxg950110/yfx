package com.yfx.clinical.service.impl;

import com.yfx.clinical.dto.ClinicalDocumentResponse;
import com.yfx.clinical.dto.ClinicalEncounterResponse;
import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.dto.DataCenterOverviewResponse;
import com.yfx.clinical.dto.InterventionDraftResponse;
import com.yfx.clinical.dto.LabExamReportResponse;
import com.yfx.clinical.dto.MedicationOrderResponse;
import com.yfx.clinical.dto.MetricRecordResponse;
import com.yfx.clinical.dto.PatientDataQualityResponse;
import com.yfx.clinical.dto.PatientDiagnosisResponse;
import com.yfx.clinical.dto.PatientDossierResponse;
import com.yfx.clinical.dto.PatientProfileResponse;
import com.yfx.clinical.entity.ClinicalDocument;
import com.yfx.clinical.entity.ClinicalEncounter;
import com.yfx.clinical.entity.LabExamReport;
import com.yfx.clinical.entity.MedicationOrder;
import com.yfx.clinical.entity.PatientDiagnosis;
import com.yfx.clinical.entity.PatientEnrollment;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.repository.ClinicalDocumentRepository;
import com.yfx.clinical.repository.ClinicalEncounterRepository;
import com.yfx.clinical.repository.InterventionDraftRepository;
import com.yfx.clinical.repository.LabExamReportRepository;
import com.yfx.clinical.repository.MedicationOrderRepository;
import com.yfx.clinical.repository.MetricRecordRepository;
import com.yfx.clinical.repository.PatientDiagnosisRepository;
import com.yfx.clinical.repository.PatientProfileRepository;
import com.yfx.clinical.service.DataCenterService;
import com.yfx.clinical.service.MetricIngestionService;
import com.yfx.clinical.service.PatientEnrollmentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 医疗 AI 数据中心核心服务实现类。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class DataCenterServiceImpl implements DataCenterService {

    private static final Logger log = LoggerFactory.getLogger(DataCenterServiceImpl.class);

    private static final int WEIGHT_BASELINE = 15;
    private static final int WEIGHT_ENCOUNTER = 15;
    private static final int WEIGHT_DIAGNOSIS = 20;
    private static final int WEIGHT_MEDICATION = 20;
    private static final int WEIGHT_REPORT = 15;
    private static final int WEIGHT_METRIC = 15;

    private static final String MISSING_BASELINE = "缺少基线人口学信息";
    private static final String MISSING_ENCOUNTER = "缺少就诊记录";
    private static final String MISSING_DIAGNOSIS = "缺少诊断记录";
    private static final String MISSING_MEDICATION = "缺少用药医嘱";
    private static final String MISSING_REPORT = "缺少检验检查报告";
    private static final String MISSING_METRIC = "缺少监测指标";

    private final PatientProfileRepository profileRepository;
    private final ClinicalEncounterRepository encounterRepository;
    private final PatientDiagnosisRepository diagnosisRepository;
    private final MedicationOrderRepository medicationRepository;
    private final LabExamReportRepository reportRepository;
    private final ClinicalDocumentRepository documentRepository;
    private final MetricRecordRepository metricRepository;
    private final InterventionDraftRepository draftRepository;
    private final PatientEnrollmentService enrollmentService;
    private final MetricIngestionService ingestionService;

    /**
     * 全参构造函数，注入全部协作仓储与领域服务组件。
     *
     * @param profileRepository 患者档案仓储
     * @param encounterRepository 就诊仓储
     * @param diagnosisRepository 诊断仓储
     * @param medicationRepository 医嘱仓储
     * @param reportRepository 报告仓储
     * @param documentRepository 文书仓储
     * @param metricRepository 指标仓储
     * @param draftRepository 干预草稿仓储
     * @param enrollmentService 入组管理服务
     * @param ingestionService 指标摄取服务
     */
    public DataCenterServiceImpl(
            PatientProfileRepository profileRepository,
            ClinicalEncounterRepository encounterRepository,
            PatientDiagnosisRepository diagnosisRepository,
            MedicationOrderRepository medicationRepository,
            LabExamReportRepository reportRepository,
            ClinicalDocumentRepository documentRepository,
            MetricRecordRepository metricRepository,
            InterventionDraftRepository draftRepository,
            PatientEnrollmentService enrollmentService,
            MetricIngestionService ingestionService) {
        this.profileRepository = profileRepository;
        this.encounterRepository = encounterRepository;
        this.diagnosisRepository = diagnosisRepository;
        this.medicationRepository = medicationRepository;
        this.reportRepository = reportRepository;
        this.documentRepository = documentRepository;
        this.metricRepository = metricRepository;
        this.draftRepository = draftRepository;
        this.enrollmentService = enrollmentService;
        this.ingestionService = ingestionService;
    }

    private static boolean isBaselineComplete(PatientProfile patient) {
        return patient.getGender() != null && !patient.getGender().isBlank()
                && patient.getBirthDate() != null
                && patient.getPatientNo() != null && !patient.getPatientNo().isBlank();
    }

    private static Map<Long, Long> toCountMap(List<Object[]> rows) {
        Map<Long, Long> map = new HashMap<>();
        if (rows != null) {
            for (Object[] row : rows) {
                if (row.length >= 2 && row[0] instanceof Number idNum && row[1] instanceof Number count) {
                    map.put(idNum.longValue(), count.longValue());
                }
            }
        }
        return map;
    }

    private static LocalDateTime parseDateTime(String text, String fieldName) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            String normalized = text.trim();
            if (normalized.contains(" ") && !normalized.contains("T")) {
                normalized = normalized.replace(' ', 'T');
            }
            return LocalDateTime.parse(normalized);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("无效的时间格式: " + fieldName + "=" + text);
        }
    }

    private static LocalDate parseDate(String text, String fieldName) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("无效的日期格式: " + fieldName + "=" + text);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PatientDataQualityResponse computePatientQuality(Long patientId) {
        PatientProfile patient = profileRepository.findById(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found: " + patientId));

        int baselineScore = isBaselineComplete(patient) ? WEIGHT_BASELINE : 0;
        int encounterScore = encounterRepository.countByPatientId(patientId) > 0 ? WEIGHT_ENCOUNTER : 0;
        int diagnosisScore = diagnosisRepository.countByPatientId(patientId) > 0 ? WEIGHT_DIAGNOSIS : 0;
        int medicationScore = medicationRepository.countByPatientId(patientId) > 0 ? WEIGHT_MEDICATION : 0;
        int reportScore = reportRepository.countByPatientId(patientId) > 0 ? WEIGHT_REPORT : 0;
        int metricScore = metricRepository.countByPatientId(patientId) > 0 ? WEIGHT_METRIC : 0;

        int total = baselineScore + encounterScore + diagnosisScore + medicationScore + reportScore + metricScore;

        List<String> missing = new ArrayList<>();
        if (baselineScore == 0) {
            missing.add(MISSING_BASELINE);
        }
        if (encounterScore == 0) {
            missing.add(MISSING_ENCOUNTER);
        }
        if (diagnosisScore == 0) {
            missing.add(MISSING_DIAGNOSIS);
        }
        if (medicationScore == 0) {
            missing.add(MISSING_MEDICATION);
        }
        if (reportScore == 0) {
            missing.add(MISSING_REPORT);
        }
        if (metricScore == 0) {
            missing.add(MISSING_METRIC);
        }

        return new PatientDataQualityResponse(
                patient.getId(),
                patient.getPatientPseudoId(),
                total,
                baselineScore,
                encounterScore,
                diagnosisScore,
                medicationScore,
                reportScore,
                metricScore,
                missing,
                LocalDateTime.now()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientDataQualityResponse> getAllPatientsQuality() {
        List<PatientProfile> patients = profileRepository.findAll();
        if (patients.isEmpty()) {
            return List.of();
        }

        Map<Long, Long> encCounts = toCountMap(encounterRepository.countGroupByPatientId());
        Map<Long, Long> diagCounts = toCountMap(diagnosisRepository.countGroupByPatientId());
        Map<Long, Long> medCounts = toCountMap(medicationRepository.countGroupByPatientId());
        Map<Long, Long> repCounts = toCountMap(reportRepository.countGroupByPatientId());
        Map<Long, Long> metCounts = toCountMap(metricRepository.countGroupByPatientId());

        LocalDateTime now = LocalDateTime.now();
        List<PatientDataQualityResponse> results = new ArrayList<>(patients.size());

        for (PatientProfile p : patients) {
            Long pid = p.getId();
            int baselineScore = isBaselineComplete(p) ? WEIGHT_BASELINE : 0;
            int encounterScore = encCounts.getOrDefault(pid, 0L) > 0 ? WEIGHT_ENCOUNTER : 0;
            int diagnosisScore = diagCounts.getOrDefault(pid, 0L) > 0 ? WEIGHT_DIAGNOSIS : 0;
            int medicationScore = medCounts.getOrDefault(pid, 0L) > 0 ? WEIGHT_MEDICATION : 0;
            int reportScore = repCounts.getOrDefault(pid, 0L) > 0 ? WEIGHT_REPORT : 0;
            int metricScore = metCounts.getOrDefault(pid, 0L) > 0 ? WEIGHT_METRIC : 0;

            int total = baselineScore + encounterScore + diagnosisScore + medicationScore + reportScore + metricScore;

            List<String> missing = new ArrayList<>();
            if (baselineScore == 0) {
                missing.add(MISSING_BASELINE);
            }
            if (encounterScore == 0) {
                missing.add(MISSING_ENCOUNTER);
            }
            if (diagnosisScore == 0) {
                missing.add(MISSING_DIAGNOSIS);
            }
            if (medicationScore == 0) {
                missing.add(MISSING_MEDICATION);
            }
            if (reportScore == 0) {
                missing.add(MISSING_REPORT);
            }
            if (metricScore == 0) {
                missing.add(MISSING_METRIC);
            }

            results.add(new PatientDataQualityResponse(
                    pid,
                    p.getPatientPseudoId(),
                    total,
                    baselineScore,
                    encounterScore,
                    diagnosisScore,
                    medicationScore,
                    reportScore,
                    metricScore,
                    missing,
                    now
            ));
        }

        return results;
    }

    @Override
    @Transactional(readOnly = true)
    public DataCenterOverviewResponse getOverview() {
        long totalPatients = profileRepository.count();
        long totalEncounters = encounterRepository.count();
        long totalDiagnoses = diagnosisRepository.count();
        long totalMedications = medicationRepository.count();
        long totalReports = reportRepository.count();
        long totalDocuments = documentRepository.count();

        List<PatientDataQualityResponse> allQuality = getAllPatientsQuality();
        double avgScore = 0.0;
        Map<String, Long> missingCounts = new LinkedHashMap<>();
        missingCounts.put(MISSING_BASELINE, 0L);
        missingCounts.put(MISSING_ENCOUNTER, 0L);
        missingCounts.put(MISSING_DIAGNOSIS, 0L);
        missingCounts.put(MISSING_MEDICATION, 0L);
        missingCounts.put(MISSING_REPORT, 0L);
        missingCounts.put(MISSING_METRIC, 0L);

        if (!allQuality.isEmpty()) {
            double sum = 0.0;
            for (PatientDataQualityResponse q : allQuality) {
                sum += q.score();
                for (String m : q.missingDomains()) {
                    missingCounts.put(m, missingCounts.getOrDefault(m, 0L) + 1);
                }
            }
            avgScore = Math.round((sum / allQuality.size()) * 10.0) / 10.0;
        }

        return new DataCenterOverviewResponse(
                totalPatients,
                totalEncounters,
                totalDiagnoses,
                totalMedications,
                totalReports,
                totalDocuments,
                avgScore,
                missingCounts
        );
    }

    @Override
    @Transactional(readOnly = true)
    public PatientDossierResponse getPatientDossier(Long patientId) {
        PatientProfile patient = profileRepository.findById(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found: " + patientId));

        PatientDataQualityResponse quality = computePatientQuality(patientId);

        List<ClinicalEncounterResponse> encounters = encounterRepository.findByPatientIdOrderByVisitAtDesc(patientId)
                .stream()
                .map(ClinicalEncounterResponse::from)
                .toList();

        List<PatientDiagnosisResponse> diagnoses = diagnosisRepository.findByPatientIdOrderByDiagnosedAtDesc(patientId)
                .stream()
                .map(PatientDiagnosisResponse::from)
                .toList();

        List<MedicationOrderResponse> medications = medicationRepository.findByPatientIdOrderByStartDateDesc(patientId)
                .stream()
                .map(MedicationOrderResponse::from)
                .toList();

        List<LabExamReportResponse> labExamReports = reportRepository.findByPatientIdOrderByReportedAtDesc(patientId)
                .stream()
                .map(LabExamReportResponse::from)
                .toList();

        List<ClinicalDocumentResponse> clinicalDocuments = documentRepository.findByPatientIdOrderByAuthoredAtDesc(patientId)
                .stream()
                .map(ClinicalDocumentResponse::from)
                .toList();

        List<MetricRecordResponse> metrics = metricRepository.findByPatientIdOrderByMeasuredAtDesc(patientId)
                .stream()
                .map(MetricRecordResponse::from)
                .toList();

        List<InterventionDraftResponse> interventionDrafts = draftRepository.findByPatientId(patientId)
                .stream()
                .map(InterventionDraftResponse::from)
                .toList();

        return new PatientDossierResponse(
                PatientProfileResponse.from(patient),
                quality,
                encounters,
                diagnoses,
                medications,
                labExamReports,
                clinicalDocuments,
                metrics,
                interventionDrafts
        );
    }

    @Override
    public Map<String, Object> commitBundle(CommitClinicalBundleRequest request) {
        Long patientId = request.patientId();
        PatientProfile patient = null;
        if (patientId != null) {
            patient = profileRepository.findById(patientId).orElse(null);
        }
        if (patient == null && request.patientPseudoId() != null) {
            patient = profileRepository.findByPatientPseudoId(request.patientPseudoId()).orElse(null);
        }
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found");
        }
        patientId = patient.getId();

        Long encounterId = null;
        if (request.encounter() != null) {
            CommitClinicalBundleRequest.EncounterRequest encReq = request.encounter();
            LocalDateTime visitAt = parseDateTime(encReq.visitAt(), "visitAt");
            LocalDateTime dischargeAt = parseDateTime(encReq.dischargeAt(), "dischargeAt");

            Optional<ClinicalEncounter> existing = encounterRepository.findByPatientIdAndEncounterNo(patientId, encReq.encounterNo());
            ClinicalEncounter encounter;
            if (existing.isPresent()) {
                encounter = existing.get();
            } else {
                encounter = new ClinicalEncounter();
                encounter.setPatientId(patientId);
                encounter.setEncounterNo(encReq.encounterNo());
                encounter.setEncounterType(encReq.encounterType());
                encounter.setDepartment(encReq.department());
                encounter.setAttendingDoctor(encReq.attendingDoctor());
                encounter.setVisitAt(visitAt);
                encounter.setDischargeAt(dischargeAt);
                encounter.setChiefComplaint(encReq.chiefComplaint());
                encounter.setRawEventId(encReq.rawEventId());
                encounter = encounterRepository.save(encounter);
            }
            encounterId = encounter.getId();
        }

        int diagnosesCount = 0;
        int newCandidatesCount = 0;
        if (request.diagnoses() != null) {
            String screeningDoctor = (request.encounter() != null && request.encounter().attendingDoctor() != null)
                    ? request.encounter().attendingDoctor() : "SYSTEM";
            Set<String> seenDiagnosisKeys = new HashSet<>();
            for (CommitClinicalBundleRequest.DiagnosisRequest dReq : request.diagnoses()) {
                LocalDateTime diagnosedAt = parseDateTime(dReq.diagnosedAt(), "diagnosedAt");

                boolean alreadyExists = false;
                String dedupKey = dReq.rawEventId() != null
                        ? "raw:" + dReq.rawEventId() + ":" + dReq.icd10Code()
                        : (encounterId != null ? "enc:" + encounterId + ":" + dReq.icd10Code() : "code:" + dReq.icd10Code());

                if (!seenDiagnosisKeys.add(dedupKey)) {
                    alreadyExists = true;
                } else if (dReq.rawEventId() != null) {
                    alreadyExists = diagnosisRepository.existsByPatientIdAndRawEventIdAndIcd10Code(patientId, dReq.rawEventId(), dReq.icd10Code());
                    if (!alreadyExists && encounterId != null) {
                        alreadyExists = diagnosisRepository.existsByPatientIdAndEncounterIdAndIcd10Code(patientId, encounterId, dReq.icd10Code());
                    }
                } else if (encounterId != null) {
                    alreadyExists = diagnosisRepository.existsByPatientIdAndEncounterIdAndIcd10Code(patientId, encounterId, dReq.icd10Code());
                } else {
                    alreadyExists = diagnosisRepository.existsByPatientIdAndIcd10Code(patientId, dReq.icd10Code());
                }

                if (!alreadyExists) {
                    PatientDiagnosis diag = new PatientDiagnosis();
                    diag.setPatientId(patientId);
                    diag.setEncounterId(encounterId);
                    diag.setIcd10Code(dReq.icd10Code());
                    diag.setDiseaseName(dReq.diseaseName());
                    diag.setDiagnosisType(dReq.diagnosisType() != null ? dReq.diagnosisType() : PatientDiagnosis.TYPE_PRIMARY);
                    diag.setDiagnosedAt(diagnosedAt);
                    diag.setSourceStatus(dReq.sourceStatus() != null ? dReq.sourceStatus() : PatientDiagnosis.STATUS_CONFIRMED);
                    diag.setRawEventId(dReq.rawEventId());
                    diagnosisRepository.save(diag);
                }
                diagnosesCount++;

                List<PatientEnrollment> screened = enrollmentService.screenCandidateByIcd10(patientId, dReq.icd10Code(), screeningDoctor);
                newCandidatesCount += screened.size();
            }
        }

        int medicationsCount = 0;
        if (request.medications() != null) {
            Set<String> seenMedicationKeys = new HashSet<>();
            for (CommitClinicalBundleRequest.MedicationRequest mReq : request.medications()) {
                LocalDate startDate = parseDate(mReq.startDate(), "startDate");
                LocalDate endDate = parseDate(mReq.endDate(), "endDate");

                boolean alreadyExists = false;
                String dedupKey = mReq.rawEventId() != null
                        ? "raw:" + mReq.rawEventId() + ":" + mReq.genericName()
                        : (encounterId != null ? "enc:" + encounterId + ":" + mReq.genericName() + ":" + startDate
                                               : "name:" + mReq.genericName() + ":" + startDate);

                if (!seenMedicationKeys.add(dedupKey)) {
                    alreadyExists = true;
                } else if (mReq.rawEventId() != null) {
                    alreadyExists = medicationRepository.existsByPatientIdAndRawEventIdAndGenericName(patientId, mReq.rawEventId(), mReq.genericName());
                    if (!alreadyExists && encounterId != null) {
                        alreadyExists = medicationRepository.existsByPatientIdAndEncounterIdAndGenericNameAndStartDate(patientId, encounterId, mReq.genericName(), startDate);
                    }
                } else if (encounterId != null) {
                    alreadyExists = medicationRepository.existsByPatientIdAndEncounterIdAndGenericNameAndStartDate(patientId, encounterId, mReq.genericName(), startDate);
                } else {
                    alreadyExists = medicationRepository.existsByPatientIdAndGenericNameAndStartDate(patientId, mReq.genericName(), startDate);
                }

                if (!alreadyExists) {
                    MedicationOrder order = new MedicationOrder();
                    order.setPatientId(patientId);
                    order.setEncounterId(encounterId);
                    order.setDrugName(mReq.drugName());
                    order.setGenericName(mReq.genericName());
                    order.setDosage(mReq.dosage());
                    order.setFrequency(mReq.frequency());
                    order.setRoute(mReq.route() != null ? mReq.route() : MedicationOrder.DEFAULT_ROUTE);
                    order.setStartDate(startDate);
                    order.setEndDate(endDate);
                    order.setStatus(mReq.status() != null ? mReq.status() : MedicationOrder.STATUS_ACTIVE);
                    order.setRawEventId(mReq.rawEventId());
                    medicationRepository.save(order);
                }
                medicationsCount++;
            }
        }

        int reportsCount = 0;
        if (request.reports() != null) {
            Set<String> seenReportKeys = new HashSet<>();
            for (CommitClinicalBundleRequest.LabReportRequest rReq : request.reports()) {
                LocalDateTime reportedAt = parseDateTime(rReq.reportedAt(), "reportedAt");

                boolean alreadyExists = false;
                String dedupKey = rReq.rawEventId() != null
                        ? "raw:" + rReq.rawEventId() + ":" + rReq.reportName()
                        : (encounterId != null ? "enc:" + encounterId + ":" + rReq.reportName() + ":" + reportedAt
                                               : "name:" + rReq.reportName() + ":" + reportedAt);

                if (!seenReportKeys.add(dedupKey)) {
                    alreadyExists = true;
                } else if (rReq.rawEventId() != null) {
                    alreadyExists = reportRepository.existsByPatientIdAndRawEventIdAndReportName(patientId, rReq.rawEventId(), rReq.reportName());
                    if (!alreadyExists && encounterId != null) {
                        alreadyExists = reportRepository.existsByPatientIdAndEncounterIdAndReportNameAndReportedAt(patientId, encounterId, rReq.reportName(), reportedAt);
                    }
                } else if (encounterId != null) {
                    alreadyExists = reportRepository.existsByPatientIdAndEncounterIdAndReportNameAndReportedAt(patientId, encounterId, rReq.reportName(), reportedAt);
                } else {
                    alreadyExists = reportRepository.existsByPatientIdAndReportNameAndReportedAt(patientId, rReq.reportName(), reportedAt);
                }

                if (!alreadyExists) {
                    LabExamReport report = new LabExamReport();
                    report.setPatientId(patientId);
                    report.setEncounterId(encounterId);
                    report.setReportType(rReq.reportType());
                    report.setReportName(rReq.reportName());
                    report.setSummaryText(rReq.summaryText());
                    report.setItemsJson(rReq.itemsJson() != null ? rReq.itemsJson() : LabExamReport.DEFAULT_ITEMS_JSON);
                    report.setReportedAt(reportedAt);
                    report.setAbnormalFlag(rReq.abnormalFlag() != null ? rReq.abnormalFlag() : LabExamReport.FLAG_NORMAL);
                    report.setRawEventId(rReq.rawEventId());
                    reportRepository.save(report);
                }
                reportsCount++;
            }
        }

        int documentsCount = 0;
        if (request.documents() != null) {
            Set<String> seenDocumentKeys = new HashSet<>();
            for (CommitClinicalBundleRequest.ClinicalDocumentRequest docReq : request.documents()) {
                LocalDateTime authoredAt = parseDateTime(docReq.authoredAt(), "authoredAt");

                boolean alreadyExists = false;
                String dedupKey = docReq.rawEventId() != null
                        ? "raw:" + docReq.rawEventId() + ":" + docReq.title()
                        : (encounterId != null ? "enc:" + encounterId + ":" + docReq.title()
                                               : "title:" + docReq.title() + ":" + authoredAt);

                if (!seenDocumentKeys.add(dedupKey)) {
                    alreadyExists = true;
                } else if (docReq.rawEventId() != null) {
                    alreadyExists = documentRepository.existsByPatientIdAndRawEventIdAndTitle(patientId, docReq.rawEventId(), docReq.title());
                    if (!alreadyExists && encounterId != null) {
                        alreadyExists = documentRepository.existsByPatientIdAndEncounterIdAndTitle(patientId, encounterId, docReq.title());
                    }
                } else if (encounterId != null) {
                    alreadyExists = documentRepository.existsByPatientIdAndEncounterIdAndTitle(patientId, encounterId, docReq.title());
                } else {
                    alreadyExists = documentRepository.existsByPatientIdAndTitleAndAuthoredAt(patientId, docReq.title(), authoredAt);
                }

                if (!alreadyExists) {
                    ClinicalDocument doc = new ClinicalDocument();
                    doc.setPatientId(patientId);
                    doc.setEncounterId(encounterId);
                    doc.setDocType(docReq.docType());
                    doc.setTitle(docReq.title());
                    doc.setContentText(docReq.contentText());
                    doc.setStructuredJson(docReq.structuredJson() != null ? docReq.structuredJson() : ClinicalDocument.DEFAULT_STRUCTURED_JSON);
                    doc.setAuthoredAt(authoredAt);
                    doc.setRawEventId(docReq.rawEventId());
                    documentRepository.save(doc);
                }
                documentsCount++;
            }
        }

        int metricsCount = 0;
        if (request.metrics() != null) {
            for (CommitClinicalBundleRequest.MetricRequest metReq : request.metrics()) {
                LocalDateTime measuredAt = parseDateTime(metReq.measuredAt(), "measuredAt");
                if (measuredAt == null) {
                    measuredAt = LocalDateTime.now();
                }
                String diseaseCode = metReq.diseaseCode() != null ? metReq.diseaseCode() : "T2DM";
                String srcSys = metReq.sourceSystem() != null ? metReq.sourceSystem() : "HIS_LIS";
                String src = metReq.source() != null ? metReq.source() : "BUNDLE";
                String proc = metReq.processedBy() != null ? metReq.processedBy() : "DOCTOR";
                String tags = metReq.contextTagsJson() != null ? metReq.contextTagsJson() : "{}";

                ingestionService.commitEnrichedMetric(
                        patientId,
                        diseaseCode,
                        metReq.rawEventId(),
                        srcSys,
                        metReq.externalCode(),
                        metReq.sourceUnit(),
                        metReq.value(),
                        measuredAt,
                        src,
                        proc,
                        tags
                );
                metricsCount++;
            }
        }

        log.info("全维临床数据包落库完成，patientId={}, encounterId={}, 诊断={}, 用药={}, 报告={}, 文书={}, 指标={}",
                patientId, encounterId, diagnosesCount, medicationsCount, reportsCount, documentsCount, metricsCount);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("patientId", patientId);
        result.put("encounterId", encounterId);
        result.put("diagnosesCount", diagnosesCount);
        result.put("medicationsCount", medicationsCount);
        result.put("reportsCount", reportsCount);
        result.put("documentsCount", documentsCount);
        result.put("metricsCount", metricsCount);
        result.put("newCandidatesCount", newCandidatesCount);
        return result;
    }
}
