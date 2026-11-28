package com.yfx.clinical.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.entity.DiseaseTemplate;
import com.yfx.clinical.entity.MetricRecord;
import com.yfx.clinical.entity.PatientEnrollment;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.entity.ResearchAuditLog;
import com.yfx.clinical.entity.ResearchCrfRecord;
import com.yfx.clinical.entity.ResearchProject;
import com.yfx.clinical.entity.ResearchSubject;
import com.yfx.clinical.repository.DiseaseTemplateRepository;
import com.yfx.clinical.repository.MetricRecordRepository;
import com.yfx.clinical.repository.PatientEnrollmentRepository;
import com.yfx.clinical.repository.PatientProfileRepository;
import com.yfx.clinical.repository.ResearchAuditLogRepository;
import com.yfx.clinical.repository.ResearchCrfRecordRepository;
import com.yfx.clinical.repository.ResearchProjectRepository;
import com.yfx.clinical.repository.ResearchSubjectRepository;
import com.yfx.clinical.service.ResearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 临床科研核心业务服务实现类。
 */
@Service
public class ResearchServiceImpl implements ResearchService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ResearchServiceImpl.class);

    /**
     * 审计操作类型：队列筛查。
     */
    public static final String ACTION_SCREEN = "SCREEN";

    /**
     * 审计操作类型：基线 CRF 对齐构建。
     */
    public static final String ACTION_BUILD_CRF = "BUILD_CRF";

    /**
     * 审计操作类型：科研去标识化数据导出。
     */
    public static final String ACTION_EXPORT = "EXPORT";

    /**
     * 基线访视编码。
     */
    public static final String VISIT_BASELINE = "BASELINE";

    /**
     * 质控状态：自动填报。
     */
    public static final String QC_AUTO_FILLED = "AUTO_FILLED";

    /**
     * 科研受试者脱敏编号格式化模板。
     */
    public static final String SUBJECT_CODE_FORMAT = "SUBJ-%04d";

    /**
     * 默认空 JSON 占位符。
     */
    public static final String DEFAULT_JSON = "{}";

    /**
     * 活跃状态。
     */
    public static final String STATUS_ACTIVE = "ACTIVE";

    /**
     * 年龄下限默认值。
     */
    public static final int DEFAULT_MIN_AGE = 0;

    /**
     * 年龄上限默认值。
     */
    public static final int DEFAULT_MAX_AGE = 120;

    private final ResearchProjectRepository projectRepo;
    private final ResearchSubjectRepository subjectRepo;
    private final ResearchCrfRecordRepository crfRepo;
    private final ResearchAuditLogRepository auditRepo;
    private final DiseaseTemplateRepository diseaseRepo;
    private final PatientProfileRepository profileRepo;
    private final PatientEnrollmentRepository enrollmentRepo;
    private final MetricRecordRepository metricRepo;
    private final ObjectMapper objectMapper;

    /**
     * 构造临床科研业务服务实现。
     *
     * @param projectRepo 科研项目数据仓库
     * @param subjectRepo 科研受试者数据仓库
     * @param crfRepo CRF数据记录仓库
     * @param auditRepo 科研审计日志仓库
     * @param diseaseRepo 专病知识库模板仓库
     * @param profileRepo 患者档案仓库
     * @param enrollmentRepo 专病入组仓库
     * @param metricRepo 临床指标记录仓库
     * @param objectMapper JSON 序列化组件
     */
    public ResearchServiceImpl(
            ResearchProjectRepository projectRepo,
            ResearchSubjectRepository subjectRepo,
            ResearchCrfRecordRepository crfRepo,
            ResearchAuditLogRepository auditRepo,
            DiseaseTemplateRepository diseaseRepo,
            PatientProfileRepository profileRepo,
            PatientEnrollmentRepository enrollmentRepo,
            MetricRecordRepository metricRepo,
            ObjectMapper objectMapper
    ) {
        this.projectRepo = projectRepo;
        this.subjectRepo = subjectRepo;
        this.crfRepo = crfRepo;
        this.auditRepo = auditRepo;
        this.diseaseRepo = diseaseRepo;
        this.profileRepo = profileRepo;
        this.enrollmentRepo = enrollmentRepo;
        this.metricRepo = metricRepo;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ResearchProject createProject(
            String title,
            String diseaseCode,
            String piDoctorId,
            String irbApprovalNo,
            String studyType,
            String criteriaJson
    ) {
        if (irbApprovalNo == null || irbApprovalNo.isBlank()) {
            throw new IllegalArgumentException("IRB approval number is required for research projects");
        }
        if (diseaseCode == null || diseaseCode.isBlank()) {
            throw new IllegalArgumentException("Disease code is required for research projects");
        }
        diseaseRepo.findByCode(diseaseCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown disease: " + diseaseCode));

        ResearchProject project = new ResearchProject();
        project.setTitle(title);
        project.setDiseaseCode(diseaseCode);
        project.setPiDoctorId(piDoctorId);
        project.setIrbApprovalNo(irbApprovalNo.trim());
        project.setStudyType(studyType);
        project.setCriteriaJson(criteriaJson == null || criteriaJson.isBlank() ? DEFAULT_JSON : criteriaJson);
        project.setStatus(STATUS_ACTIVE);
        project.setCreatedAt(LocalDateTime.now());
        return projectRepo.save(project);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ResearchProject> listProjects() {
        return projectRepo.findAll();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<ResearchSubject> screenCohort(Long projectId, String actorId) {
        ResearchProject project = projectRepo.findById(projectId)
                .orElseThrow(() -> new IllegalArgumentException("Project not found: " + projectId));
        DiseaseTemplate disease = diseaseRepo.findByCode(project.getDiseaseCode())
                .orElseThrow(() -> new IllegalArgumentException("Unknown disease: " + project.getDiseaseCode()));

        JsonNode criteria;
        try {
            criteria = objectMapper.readTree(project.getCriteriaJson());
        } catch (JsonProcessingException e) {
            LOGGER.warn("解析科研项目筛选条件 JSON 失败，使用默认空条件: projectId={}", projectId, e);
            criteria = objectMapper.createObjectNode();
        }

        int minAge = criteria.path("minAge").asInt(DEFAULT_MIN_AGE);
        int maxAge = criteria.path("maxAge").asInt(DEFAULT_MAX_AGE);
        String metricCode = criteria.path("metricCode").asText("");
        double minMetric = criteria.has("minMetricValue")
                ? criteria.path("minMetricValue").asDouble()
                : Double.NEGATIVE_INFINITY;

        int seq = subjectRepo.findByProjectId(projectId).size() + 1;
        List<ResearchSubject> result = new ArrayList<>();
        List<PatientProfile> allPatients = profileRepo.findAll();

        for (PatientProfile p : allPatients) {
            Optional<PatientEnrollment> enrollment = enrollmentRepo.findByPatientIdAndDiseaseId(p.getId(), disease.getId());
            if (enrollment.isEmpty() || !STATUS_ACTIVE.equals(enrollment.get().getScreeningStatus())) {
                continue;
            }

            int age = Period.between(p.getBirthDate(), LocalDate.now()).getYears();
            if (age < minAge || age > maxAge) {
                continue;
            }

            if (!metricCode.isBlank()) {
                List<MetricRecord> patientMetrics = metricRepo.findByPatientIdOrderByMeasuredAtDesc(p.getId());
                boolean hasMatch = patientMetrics.stream()
                        .anyMatch(m -> Objects.equals(metricCode, m.getMetricCode())
                                && m.getValueNum() != null
                                && m.getValueNum() >= minMetric);
                if (!hasMatch) {
                    continue;
                }
            }

            if (subjectRepo.findByProjectIdAndPatientId(projectId, p.getId()).isEmpty()) {
                ResearchSubject subject = new ResearchSubject();
                subject.setProjectId(projectId);
                subject.setPatientId(p.getId());
                subject.setSubjectCode(String.format(SUBJECT_CODE_FORMAT, seq++));
                subject.setGroupArm(ResearchSubject.DEFAULT_GROUP_ARM);
                subject.setInclusionStatus(ResearchSubject.STATUS_INCLUDED);
                subject.setEnrolledAt(LocalDateTime.now());
                result.add(subjectRepo.save(subject));
            }
        }

        recordAudit(projectId, actorId, ACTION_SCREEN, project.getCriteriaJson());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<ResearchCrfRecord> alignBaselineCrf(Long projectId, String actorId) {
        List<ResearchSubject> subjects = subjectRepo.findByProjectId(projectId);
        List<ResearchCrfRecord> records = new ArrayList<>();

        for (ResearchSubject subj : subjects) {
            PatientProfile p = profileRepo.findById(subj.getPatientId())
                    .orElseThrow(() -> new IllegalStateException("Patient profile not found for subject: " + subj.getId()));

            int age = Period.between(p.getBirthDate(), LocalDate.now()).getYears();
            int decade = (age / 10) * 10;
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("ageGroup", decade + "-" + (decade + 9));
            values.put("gender", p.getGender());

            List<MetricRecord> metrics = metricRepo.findByPatientIdOrderByMeasuredAtDesc(p.getId());
            for (MetricRecord m : metrics) {
                values.putIfAbsent(m.getMetricCode(), m.getValueNum());
            }

            ResearchCrfRecord crf = crfRepo
                    .findByProjectIdAndSubjectIdAndVisitCode(projectId, subj.getId(), VISIT_BASELINE)
                    .orElseGet(ResearchCrfRecord::new);
            crf.setProjectId(projectId);
            crf.setSubjectId(subj.getId());
            crf.setVisitCode(VISIT_BASELINE);

            try {
                crf.setValuesJson(objectMapper.writeValueAsString(values));
            } catch (JsonProcessingException e) {
                LOGGER.error("CRF 指标数据 JSON 序列化失败: projectId={}, subjectId={}", projectId, subj.getId(), e);
                crf.setValuesJson(DEFAULT_JSON);
            }
            crf.setQcStatus(QC_AUTO_FILLED);
            crf.setUpdatedAt(LocalDateTime.now());
            records.add(crfRepo.save(crf));
        }

        recordAudit(projectId, actorId, ACTION_BUILD_CRF, "{\"visit\":\"BASELINE\"}");
        return records;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<Map<String, Object>> exportDeidentifiedMatrix(Long projectId, String actorId) {
        Map<Long, String> subjectCodes = new HashMap<>();
        subjectRepo.findByProjectId(projectId).forEach(s -> subjectCodes.put(s.getId(), s.getSubjectCode()));

        List<Map<String, Object>> rows = new ArrayList<>();
        for (ResearchCrfRecord r : crfRepo.findByProjectId(projectId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("subjectCode", subjectCodes.get(r.getSubjectId()));
            row.put("visitCode", r.getVisitCode());
            row.put("qcStatus", r.getQcStatus());

            try {
                JsonNode vals = objectMapper.readTree(r.getValuesJson());
                vals.fields().forEachRemaining(entry -> {
                    String key = entry.getKey();
                    if (!Objects.equals(key, "name")
                            && !Objects.equals(key, "patientNo")
                            && !Objects.equals(key, "phoneMasked")
                            && !Objects.equals(key, "birthDate")
                            && !Objects.equals(key, "patientId")) {
                        row.put(key, entry.getValue().asText());
                    }
                });
            } catch (JsonProcessingException e) {
                LOGGER.warn("解析 CRF 记录 valuesJson 失败: recordId={}", r.getId(), e);
            }
            rows.add(row);
        }

        recordAudit(projectId, actorId, ACTION_EXPORT, "{\"count\":" + rows.size() + "}");
        return rows;
    }

    private void recordAudit(Long projectId, String actorId, String action, String paramsJson) {
        ResearchAuditLog log = new ResearchAuditLog();
        log.setProjectId(projectId);
        log.setActorId(actorId);
        log.setAction(action);
        log.setParamsJson(paramsJson == null || paramsJson.isBlank() ? DEFAULT_JSON : paramsJson);
        log.setCreatedAt(LocalDateTime.now());
        auditRepo.save(log);
    }
}
