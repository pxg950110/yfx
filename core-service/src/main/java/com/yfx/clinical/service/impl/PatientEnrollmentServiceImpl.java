package com.yfx.clinical.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.entity.DiseaseTemplate;
import com.yfx.clinical.entity.PatientEnrollment;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.repository.DiseaseTemplateRepository;
import com.yfx.clinical.repository.PatientEnrollmentRepository;
import com.yfx.clinical.repository.PatientProfileRepository;
import com.yfx.clinical.service.PatientEnrollmentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 患者档案与专病入组服务实现类。
 */
@Service
public class PatientEnrollmentServiceImpl implements PatientEnrollmentService {

    private static final Logger log = LoggerFactory.getLogger(PatientEnrollmentServiceImpl.class);

    private static final String PSEUDO_PREFIX = "PSEUDO-";
    private static final String DEFAULT_JSON = "{}";
    private static final String FIELD_ICD10_PREFIXES = "icd10Prefixes";
    private static final String REASON_PREFIX = "Matched ICD-10: ";
    private static final int PSEUDO_RANDOM_LENGTH = 12;

    private final PatientProfileRepository profileRepo;
    private final PatientEnrollmentRepository enrollmentRepo;
    private final DiseaseTemplateRepository diseaseRepo;
    private final ObjectMapper objectMapper;

    /**
     * 构造患者档案与专病入组服务。
     *
     * @param profileRepo 患者档案数据访问仓库
     * @param enrollmentRepo 入组记录数据访问仓库
     * @param diseaseRepo 疾病知识模板数据访问仓库
     * @param objectMapper JSON 序列化工具
     */
    public PatientEnrollmentServiceImpl(
            PatientProfileRepository profileRepo,
            PatientEnrollmentRepository enrollmentRepo,
            DiseaseTemplateRepository diseaseRepo,
            ObjectMapper objectMapper) {
        this.profileRepo = profileRepo;
        this.enrollmentRepo = enrollmentRepo;
        this.diseaseRepo = diseaseRepo;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public PatientProfile createPatient(String patientNo, String name, String gender, LocalDate birthDate,
                                        String phoneMasked, String baselineJson) {
        return profileRepo.findByPatientNo(patientNo).orElseGet(() -> {
            PatientProfile profile = new PatientProfile();
            profile.setPatientNo(patientNo);
            profile.setPatientPseudoId(generatePseudoId());
            profile.setName(name);
            profile.setGender(gender);
            profile.setBirthDate(birthDate);
            profile.setPhoneMasked(phoneMasked);
            profile.setBaselineJson((baselineJson == null || baselineJson.isBlank()) ? DEFAULT_JSON : baselineJson);
            return profileRepo.save(profile);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientProfile> listAllPatients() {
        return profileRepo.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientEnrollment> listCandidates() {
        return enrollmentRepo.findByScreeningStatus(PatientEnrollment.STATUS_CANDIDATE);
    }

    @Override
    @Transactional
    public List<PatientEnrollment> screenCandidateByIcd10(Long patientId, String icd10Code, String doctorId) {
        List<PatientEnrollment> created = new ArrayList<>();
        List<DiseaseTemplate> templates = diseaseRepo.findAll();
        for (DiseaseTemplate dt : templates) {
            if (!DiseaseTemplate.STATUS_ACTIVE.equals(dt.getStatus())) {
                continue;
            }
            if (matchesIcdPrefix(dt.getScreeningRulesJson(), icd10Code)) {
                Optional<PatientEnrollment> existing = enrollmentRepo.findByPatientIdAndDiseaseId(patientId, dt.getId());
                if (existing.isEmpty()) {
                    PatientEnrollment pe = new PatientEnrollment();
                    pe.setPatientId(patientId);
                    pe.setDiseaseId(dt.getId());
                    pe.setDoctorId(doctorId);
                    pe.setScreeningStatus(PatientEnrollment.STATUS_CANDIDATE);
                    pe.setScreeningReason(REASON_PREFIX + icd10Code);
                    pe.setCustomTargetsJson(DEFAULT_JSON);
                    created.add(enrollmentRepo.save(pe));
                }
            }
        }
        return created;
    }

    @Override
    @Transactional
    public PatientEnrollment enrollDirect(Long patientId, String diseaseCode, String doctorId, String customTargetsJson) {
        profileRepo.findById(patientId)
                .orElseThrow(() -> new IllegalArgumentException("Patient not found: " + patientId));
        DiseaseTemplate dt = diseaseRepo.findByCode(diseaseCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown disease: " + diseaseCode));
        Optional<PatientEnrollment> existingOpt = enrollmentRepo.findByPatientIdAndDiseaseId(patientId, dt.getId());
        if (existingOpt.isPresent()) {
            PatientEnrollment existing = existingOpt.get();
            if (PatientEnrollment.STATUS_CANDIDATE.equals(existing.getScreeningStatus())) {
                existing.setScreeningStatus(PatientEnrollment.STATUS_ACTIVE);
                existing.setDoctorId(doctorId);
                if (customTargetsJson != null && !customTargetsJson.isBlank()) {
                    existing.setCustomTargetsJson(customTargetsJson);
                }
                return enrollmentRepo.save(existing);
            }
            return existing;
        }

        PatientEnrollment pe = new PatientEnrollment();
        pe.setPatientId(patientId);
        pe.setDiseaseId(dt.getId());
        pe.setDoctorId(doctorId);
        pe.setScreeningStatus(PatientEnrollment.STATUS_ACTIVE);
        pe.setCustomTargetsJson((customTargetsJson == null || customTargetsJson.isBlank()) ? DEFAULT_JSON : customTargetsJson);
        return enrollmentRepo.save(pe);
    }

    @Override
    @Transactional
    public PatientEnrollment confirmEnrollment(Long enrollmentId, String customTargetsJson) {
        PatientEnrollment pe = enrollmentRepo.findById(enrollmentId)
                .orElseThrow(() -> new IllegalArgumentException("Enrollment not found: " + enrollmentId));
        pe.setScreeningStatus(PatientEnrollment.STATUS_ACTIVE);
        if (customTargetsJson != null && !customTargetsJson.isBlank()) {
            pe.setCustomTargetsJson(customTargetsJson);
        }
        return enrollmentRepo.save(pe);
    }

    private String generatePseudoId() {
        String uuidSegment = UUID.randomUUID().toString().replace("-", "").substring(0, PSEUDO_RANDOM_LENGTH).toUpperCase();
        return PSEUDO_PREFIX + uuidSegment;
    }

    private boolean matchesIcdPrefix(String rulesJson, String icd10Code) {
        if (rulesJson == null || rulesJson.isBlank() || icd10Code == null || icd10Code.isBlank()) {
            return false;
        }
        try {
            JsonNode root = objectMapper.readTree(rulesJson);
            JsonNode prefixes = root.path(FIELD_ICD10_PREFIXES);
            if (prefixes.isArray()) {
                for (JsonNode p : prefixes) {
                    if (icd10Code.startsWith(p.asText())) {
                        return true;
                    }
                }
            }
            return false;
        } catch (JsonProcessingException e) {
            log.warn("解析专病筛查规则 JSON 失败: rulesJson={}, error={}", rulesJson, e.getMessage(), e);
            return false;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientEnrollment> listPatientEnrollments(Long patientId) {
        if (patientId == null) {
            return List.of();
        }
        return enrollmentRepo.findByPatientId(patientId);
    }
}
