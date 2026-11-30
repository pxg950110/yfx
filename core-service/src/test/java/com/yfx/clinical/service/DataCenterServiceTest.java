package com.yfx.clinical.service;

import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.dto.DataCenterOverviewResponse;
import com.yfx.clinical.dto.PatientDataQualityResponse;
import com.yfx.clinical.dto.PatientDossierResponse;
import com.yfx.clinical.entity.AlertEvent;
import com.yfx.clinical.entity.ClinicalEncounter;
import com.yfx.clinical.entity.PatientEnrollment;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.entity.RawClinicalEvent;
import com.yfx.clinical.repository.AlertEventRepository;
import com.yfx.clinical.repository.ClinicalDocumentRepository;
import com.yfx.clinical.repository.ClinicalEncounterRepository;
import com.yfx.clinical.repository.LabExamReportRepository;
import com.yfx.clinical.repository.MedicationOrderRepository;
import com.yfx.clinical.repository.PatientDiagnosisRepository;
import com.yfx.clinical.repository.PatientEnrollmentRepository;
import com.yfx.clinical.repository.PatientProfileRepository;
import com.yfx.clinical.repository.RawClinicalEventRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 医疗 AI 数据中心核心业务服务集成测试。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DataCenterServiceTest {

    @Autowired
    private DataCenterService dataCenterService;

    @Autowired
    private PatientEnrollmentService patientEnrollmentService;

    @Autowired
    private PatientProfileRepository patientProfileRepository;

    @Autowired
    private ClinicalEncounterRepository encounterRepository;

    @Autowired
    private PatientDiagnosisRepository diagnosisRepository;

    @Autowired
    private MedicationOrderRepository medicationRepository;

    @Autowired
    private LabExamReportRepository reportRepository;

    @Autowired
    private ClinicalDocumentRepository documentRepository;

    @Autowired
    private PatientEnrollmentRepository enrollmentRepository;

    @Autowired
    private AlertEventRepository alertEventRepository;

    @Autowired
    private RawClinicalEventRepository rawEventRepository;

    @Test
    @DisplayName("测试单患者数据质量评分：满分100分与各维度权重明细及缺失提示")
    void testComputePatientQualityWeightsAndMissingDomains() {
        // 1. 新建基础患者（仅有基线信息）
        PatientProfile p1 = patientEnrollmentService.createPatient(
                "P-DC-001", "张质量", "M", LocalDate.of(1980, 1, 1), "13900000001", "{\"bmi\":24.5}"
        );

        PatientDataQualityResponse q1 = dataCenterService.computePatientQuality(p1.getId());
        assertThat(q1.patientId()).isEqualTo(p1.getId());
        assertThat(q1.baselineScore()).isEqualTo(15);
        assertThat(q1.encounterScore()).isEqualTo(0);
        assertThat(q1.diagnosisScore()).isEqualTo(0);
        assertThat(q1.medicationScore()).isEqualTo(0);
        assertThat(q1.reportScore()).isEqualTo(0);
        assertThat(q1.metricScore()).isEqualTo(0);
        assertThat(q1.score()).isEqualTo(15);
        assertThat(q1.missingDomains()).containsExactlyInAnyOrder(
                "缺少就诊记录", "缺少诊断记录", "缺少用药医嘱", "缺少检验检查报告", "缺少监测指标"
        );

        // 2. 新建全维就诊数据并测试满分100分
        CommitClinicalBundleRequest bundle = new CommitClinicalBundleRequest(
                p1.getId(),
                p1.getPatientPseudoId(),
                new CommitClinicalBundleRequest.EncounterRequest(
                        "ENC-001", "OUTPATIENT", "内分泌科", "李医生",
                        LocalDateTime.of(2026, 11, 29, 9, 0),
                        null, "口干多饮伴体重下降1月", null
                ),
                List.of(
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "E11.2", "2型糖尿病性肾病", "PRIMARY",
                                LocalDateTime.of(2026, 11, 29, 9, 30), "CONFIRMED", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.MedicationRequest(
                                "格华止", "二甲双胍片", "0.5g", "Tid", "口服",
                                LocalDate.of(2026, 11, 29), null, "ACTIVE", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.LabReportRequest(
                                "LAB", "生化检验报告", "空腹血糖明显偏高", "[]",
                                LocalDateTime.of(2026, 11, 29, 10, 0), "CRITICAL", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                                "OUTPATIENT_NOTE", "门诊病历记录", "患者近1月口干、多饮多尿显著...",
                                "{}", LocalDateTime.of(2026, 11, 29, 9, 45), null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.MetricRequest(
                                "T2DM", null, "HIS_LIS", "FBG", "mmol/L",
                                18.5, LocalDateTime.of(2026, 11, 29, 9, 15), "HIS", "DOCTOR", "{}"
                        )
                ),
                null,
                "BATCH-001"
        );

        Map<String, Object> result = dataCenterService.commitBundle(bundle);
        assertThat(result.get("success")).isEqualTo(true);

        PatientDataQualityResponse qFull = dataCenterService.computePatientQuality(p1.getId());
        assertThat(qFull.score()).isEqualTo(100);
        assertThat(qFull.baselineScore()).isEqualTo(15);
        assertThat(qFull.encounterScore()).isEqualTo(15);
        assertThat(qFull.diagnosisScore()).isEqualTo(20);
        assertThat(qFull.medicationScore()).isEqualTo(20);
        assertThat(qFull.reportScore()).isEqualTo(15);
        assertThat(qFull.metricScore()).isEqualTo(15);
        assertThat(qFull.missingDomains()).isEmpty();
    }

    @Test
    @DisplayName("测试 commitBundle 原子落库、诊断自动触发专病入组及指标超限触发预警")
    void testCommitBundleAtomicPersistenceScreeningAndAlerts() {
        PatientProfile p = patientEnrollmentService.createPatient(
                "P-DC-002", "王共病", "F", LocalDate.of(1975, 5, 20), "13900000002", "{}"
        );

        CommitClinicalBundleRequest bundle = new CommitClinicalBundleRequest(
                p.getId(),
                p.getPatientPseudoId(),
                new CommitClinicalBundleRequest.EncounterRequest(
                        "ENC-002", "INPATIENT", "肾内科", "赵主任",
                        LocalDateTime.of(2026, 11, 28, 8, 0),
                        LocalDateTime.of(2026, 11, 29, 14, 0), "双下肢浮肿2周", null
                ),
                List.of(
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "E11.2", "2型糖尿病性肾病", "PRIMARY",
                                LocalDateTime.of(2026, 11, 28, 9, 0), "CONFIRMED", null
                        ),
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "N18.3", "慢性肾脏病3期", "COMORBIDITY",
                                LocalDateTime.of(2026, 11, 28, 9, 10), "CONFIRMED", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.MedicationRequest(
                                "科素亚", "氯沙坦钾片", "50mg", "Qd", "口服",
                                LocalDate.of(2026, 11, 28), null, "ACTIVE", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.LabReportRequest(
                                "LAB", "肾功能检验报告单", "eGFR降低，血肌酐轻度升高", "[]",
                                LocalDateTime.of(2026, 11, 28, 10, 0), "ABNORMAL", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                                "ADMISSION", "入院记录", "主诉双下肢水肿2周...",
                                "{}", LocalDateTime.of(2026, 11, 28, 8, 30), null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.MetricRequest(
                                "T2DM", null, "HIS_LIS", "FBG", "mmol/L",
                                19.2, LocalDateTime.of(2026, 11, 28, 8, 15), "HIS", "DOCTOR", "{}"
                        )
                ),
                null,
                "BATCH-002"
        );

        Map<String, Object> commitRes = dataCenterService.commitBundle(bundle);
        assertThat(commitRes.get("success")).isEqualTo(true);
        assertThat(commitRes.get("diagnosesCount")).isEqualTo(2);

        // 验证持久化
        assertThat(encounterRepository.findByPatientIdOrderByVisitAtDesc(p.getId())).hasSize(1);
        assertThat(diagnosisRepository.findByPatientIdOrderByDiagnosedAtDesc(p.getId())).hasSize(2);
        assertThat(medicationRepository.findByPatientIdOrderByStartDateDesc(p.getId())).hasSize(1);
        assertThat(reportRepository.findByPatientIdOrderByReportedAtDesc(p.getId())).hasSize(1);
        assertThat(documentRepository.findByPatientIdOrderByAuthoredAtDesc(p.getId())).hasSize(1);

        // 验证 ICD-10 自动触发 CANDIDATE 专病入组：E11 触发 T2DM，N18 触发 CKD
        List<PatientEnrollment> enrollments = enrollmentRepository.findByPatientId(p.getId());
        assertThat(enrollments).hasSize(2);
        assertThat(enrollments).allMatch(e -> PatientEnrollment.STATUS_CANDIDATE.equals(e.getScreeningStatus()));

        // 验证 19.2 mmol/L (高于 critical_high 16.7) 自动产生 CRITICAL 预警
        List<AlertEvent> alerts = alertEventRepository.findByPatientIdAndStatus(p.getId(), "PENDING");
        assertThat(alerts).isNotEmpty();
        assertThat(alerts.get(0).getSeverity()).isEqualTo("CRITICAL");
    }

    @Test
    @DisplayName("测试患者全维档案获取与全库质量大盘汇总")
    void testGetPatientDossierAndOverview() {
        PatientProfile p = patientEnrollmentService.createPatient(
                "P-DC-003", "全维查询", "M", LocalDate.of(1985, 3, 15), "13900000003", "{}"
        );

        CommitClinicalBundleRequest bundle = new CommitClinicalBundleRequest(
                p.getId(),
                p.getPatientPseudoId(),
                new CommitClinicalBundleRequest.EncounterRequest(
                        "ENC-003", "OUTPATIENT", "心内科", "钱医生",
                        LocalDateTime.of(2026, 11, 25, 10, 0),
                        null, "阵发性心悸3天", null
                ),
                List.of(
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "I10", "原发性高血压", "PRIMARY",
                                LocalDateTime.of(2026, 11, 25, 10, 30), "CONFIRMED", null
                        )
                ),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null,
                "BATCH-003"
        );
        dataCenterService.commitBundle(bundle);

        PatientDossierResponse dossier = dataCenterService.getPatientDossier(p.getId());
        assertThat(dossier.patient().id()).isEqualTo(p.getId());
        assertThat(dossier.encounters()).hasSize(1);
        assertThat(dossier.diagnoses()).hasSize(1);
        assertThat(dossier.quality().score()).isGreaterThan(0);

        DataCenterOverviewResponse overview = dataCenterService.getOverview();
        assertThat(overview.totalPatients()).isGreaterThanOrEqualTo(1);
        assertThat(overview.totalEncounters()).isGreaterThanOrEqualTo(1);
        assertThat(overview.totalDiagnoses()).isGreaterThanOrEqualTo(1);
        assertThat(overview.averageQualityScore()).isGreaterThan(0.0);

        List<PatientDataQualityResponse> allQuality = dataCenterService.getAllPatientsQuality();
        assertThat(allQuality).isNotEmpty();
    }

    @Test
    @DisplayName("测试 commitBundle 重试幂等性：相同 rawEventId 不产生重复就诊、诊断、用药、报告与文书")
    void testCommitBundleRetryIdempotencyWithSameRawEventId() {
        PatientProfile p = patientEnrollmentService.createPatient(
                "P-DC-RETRY", "重试幂等", "M", LocalDate.of(1978, 9, 9), "13900009999", "{}"
        );

        RawClinicalEvent raw = new RawClinicalEvent();
        raw.setSourceSystem("HIS");
        raw.setExternalEventId("EXT-RETRY-01");
        raw.setPatientRef(p.getPatientNo());
        raw.setEventType("EMR");
        raw.setPayloadJson("{}");
        raw.setProcessStatus("RECEIVED");
        raw = rawEventRepository.save(raw);
        Long rawEventId = raw.getId();

        CommitClinicalBundleRequest bundle = new CommitClinicalBundleRequest(
                p.getId(),
                p.getPatientPseudoId(),
                new CommitClinicalBundleRequest.EncounterRequest(
                        "ENC-RETRY-01", "OUTPATIENT", "心内科", "钱医生",
                        "2026-11-29T10:00:00", null, "阵发性心悸3天", rawEventId
                ),
                List.of(
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "I10", "原发性高血压", "PRIMARY",
                                "2026-11-29T10:15:00", "CONFIRMED", rawEventId
                        ),
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "E11.9", "2型糖尿病", "COMORBIDITY",
                                "2026-11-29T10:16:00", "CONFIRMED", rawEventId
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.MedicationRequest(
                                "络活喜", "苯磺酸氨氯地平片", "5mg", "Qd", "口服",
                                "2026-11-29", null, "ACTIVE", rawEventId
                        ),
                        new CommitClinicalBundleRequest.MedicationRequest(
                                "格华止", "盐酸二甲双胍片", "0.5g", "Bid", "口服",
                                "2026-11-29", null, "ACTIVE", rawEventId
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.LabReportRequest(
                                "ECG", "常规心电图报告", "正常心电图", "[]",
                                "2026-11-29T10:30:00", "NORMAL", rawEventId
                        ),
                        new CommitClinicalBundleRequest.LabReportRequest(
                                "LAB", "生化全套检验报告单", "空腹血糖升高", "[]",
                                "2026-11-29T10:35:00", "ABNORMAL", rawEventId
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                                "OUTPATIENT_NOTE", "门诊病历", "患者常规复诊，诉血压平稳...",
                                "{}", "2026-11-29T10:20:00", rawEventId
                        ),
                        new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                                "FOLLOW_UP", "慢病随访记录", "饮食控制指导...",
                                "{}", "2026-11-29T10:25:00", rawEventId
                        )
                ),
                List.of(),
                null,
                "BATCH-RETRY-01"
        );

        // 第一次提交
        Map<String, Object> firstCommit = dataCenterService.commitBundle(bundle);
        assertThat(firstCommit.get("success")).isEqualTo(true);

        // 验证多实体共享相同 rawEventId 时，首次提交全部持久化成功（每个子实体类型均为 2 条）
        assertThat(encounterRepository.findByPatientIdOrderByVisitAtDesc(p.getId())).hasSize(1);
        assertThat(diagnosisRepository.findByPatientIdOrderByDiagnosedAtDesc(p.getId())).hasSize(2);
        assertThat(medicationRepository.findByPatientIdOrderByStartDateDesc(p.getId())).hasSize(2);
        assertThat(reportRepository.findByPatientIdOrderByReportedAtDesc(p.getId())).hasSize(2);
        assertThat(documentRepository.findByPatientIdOrderByAuthoredAtDesc(p.getId())).hasSize(2);

        // 第二次重试提交相同 bundle（相同 rawEventId 与流水号）
        Map<String, Object> retryCommit = dataCenterService.commitBundle(bundle);
        assertThat(retryCommit.get("success")).isEqualTo(true);

        // 验证子实体重试绝对不产生任何重复记录，仍然精确保持 2 条
        assertThat(encounterRepository.findByPatientIdOrderByVisitAtDesc(p.getId())).hasSize(1);
        assertThat(diagnosisRepository.findByPatientIdOrderByDiagnosedAtDesc(p.getId())).hasSize(2);
        assertThat(medicationRepository.findByPatientIdOrderByStartDateDesc(p.getId())).hasSize(2);
        assertThat(reportRepository.findByPatientIdOrderByReportedAtDesc(p.getId())).hasSize(2);
        assertThat(documentRepository.findByPatientIdOrderByAuthoredAtDesc(p.getId())).hasSize(2);
    }

    @Test
    @DisplayName("测试 commitBundle 单次调用内列表包含重复项时安全去重且不破坏共享 rawEventId 的多项持久化")
    void testCommitBundleDeduplicationWithinSameListWithSameRawEventId() {
        PatientProfile p = patientEnrollmentService.createPatient(
                "P-DC-DEDUP-INLIST", "单包去重", "F", LocalDate.of(1982, 5, 20), "13900008888", "{}"
        );

        RawClinicalEvent raw = new RawClinicalEvent();
        raw.setSourceSystem("HIS");
        raw.setExternalEventId("EXT-INLIST-01");
        raw.setPatientRef(p.getPatientNo());
        raw.setEventType("EMR");
        raw.setPayloadJson("{}");
        raw.setProcessStatus("RECEIVED");
        raw = rawEventRepository.save(raw);
        Long rawEventId = raw.getId();

        // 构造在同一个 bundle 请求列表中包含重复项（3个输入项，其中第1项与第3项完全重复）
        CommitClinicalBundleRequest bundle = new CommitClinicalBundleRequest(
                p.getId(),
                p.getPatientPseudoId(),
                new CommitClinicalBundleRequest.EncounterRequest(
                        "ENC-INLIST-01", "OUTPATIENT", "内分泌科", "张医生",
                        "2026-11-29T11:00:00", null, "慢病复查", rawEventId
                ),
                List.of(
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "I10", "原发性高血压", "PRIMARY",
                                "2026-11-29T11:15:00", "CONFIRMED", rawEventId
                        ),
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "E11.9", "2型糖尿病", "COMORBIDITY",
                                "2026-11-29T11:16:00", "CONFIRMED", rawEventId
                        ),
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "I10", "原发性高血压（重复项）", "PRIMARY",
                                "2026-11-29T11:15:00", "CONFIRMED", rawEventId
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.MedicationRequest(
                                "络活喜", "苯磺酸氨氯地平片", "5mg", "Qd", "口服",
                                "2026-11-29", null, "ACTIVE", rawEventId
                        ),
                        new CommitClinicalBundleRequest.MedicationRequest(
                                "格华止", "盐酸二甲双胍片", "0.5g", "Bid", "口服",
                                "2026-11-29", null, "ACTIVE", rawEventId
                        ),
                        new CommitClinicalBundleRequest.MedicationRequest(
                                "络活喜同类", "苯磺酸氨氯地平片", "5mg", "Qd", "口服",
                                "2026-11-29", null, "ACTIVE", rawEventId
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.LabReportRequest(
                                "ECG", "常规心电图报告", "正常心电图", "[]",
                                "2026-11-29T11:30:00", "NORMAL", rawEventId
                        ),
                        new CommitClinicalBundleRequest.LabReportRequest(
                                "LAB", "生化全套检验报告单", "空腹血糖升高", "[]",
                                "2026-11-29T11:35:00", "ABNORMAL", rawEventId
                        ),
                        new CommitClinicalBundleRequest.LabReportRequest(
                                "ECG", "常规心电图报告", "正常心电图重复项", "[]",
                                "2026-11-29T11:30:00", "NORMAL", rawEventId
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                                "OUTPATIENT_NOTE", "门诊初诊病历", "病历内容...",
                                "{}", "2026-11-29T11:20:00", rawEventId
                        ),
                        new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                                "FOLLOW_UP", "慢病随访记录", "随访记录内容...",
                                "{}", "2026-11-29T11:25:00", rawEventId
                        ),
                        new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                                "OUTPATIENT_NOTE", "门诊初诊病历", "病历内容重复项...",
                                "{}", "2026-11-29T11:20:00", rawEventId
                        )
                ),
                List.of(),
                null,
                "BATCH-INLIST-01"
        );

        Map<String, Object> commitRes = dataCenterService.commitBundle(bundle);
        assertThat(commitRes.get("success")).isEqualTo(true);

        // 验证单次提交中，重复项被去重，有效异名项均被成功持久化（各2条）
        assertThat(encounterRepository.findByPatientIdOrderByVisitAtDesc(p.getId())).hasSize(1);
        assertThat(diagnosisRepository.findByPatientIdOrderByDiagnosedAtDesc(p.getId())).hasSize(2);
        assertThat(medicationRepository.findByPatientIdOrderByStartDateDesc(p.getId())).hasSize(2);
        assertThat(reportRepository.findByPatientIdOrderByReportedAtDesc(p.getId())).hasSize(2);
        assertThat(documentRepository.findByPatientIdOrderByAuthoredAtDesc(p.getId())).hasSize(2);

        // 重试提交再次验证幂等性
        Map<String, Object> retryRes = dataCenterService.commitBundle(bundle);
        assertThat(retryRes.get("success")).isEqualTo(true);
        assertThat(encounterRepository.findByPatientIdOrderByVisitAtDesc(p.getId())).hasSize(1);
        assertThat(diagnosisRepository.findByPatientIdOrderByDiagnosedAtDesc(p.getId())).hasSize(2);
        assertThat(medicationRepository.findByPatientIdOrderByStartDateDesc(p.getId())).hasSize(2);
        assertThat(reportRepository.findByPatientIdOrderByReportedAtDesc(p.getId())).hasSize(2);
        assertThat(documentRepository.findByPatientIdOrderByAuthoredAtDesc(p.getId())).hasSize(2);
    }

    @Test
    @DisplayName("测试时间日期格式非法时安全抛出 IllegalArgumentException")
    void testCommitBundleMalformedDateTimeThrowsIllegalArgumentException() {
        PatientProfile p = patientEnrollmentService.createPatient(
                "P-DC-MALFORMED", "非法时间", "F", LocalDate.of(1986, 6, 6), "13900006666", "{}"
        );

        // 1. visitAt 格式非法
        CommitClinicalBundleRequest badVisitAtBundle = new CommitClinicalBundleRequest(
                p.getId(),
                p.getPatientPseudoId(),
                new CommitClinicalBundleRequest.EncounterRequest(
                        "ENC-BAD-01", "OUTPATIENT", "内分泌科", "李医生",
                        "not-a-datetime", null, "主诉", null
                ),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null,
                "BATCH-BAD-01"
        );

        IllegalArgumentException ex1 = assertThrows(IllegalArgumentException.class, () ->
                dataCenterService.commitBundle(badVisitAtBundle)
        );
        assertThat(ex1.getMessage()).contains("无效的时间格式").contains("visitAt");

        // 2. measuredAt 格式非法
        CommitClinicalBundleRequest badMeasuredAtBundle = new CommitClinicalBundleRequest(
                p.getId(),
                p.getPatientPseudoId(),
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(
                        new CommitClinicalBundleRequest.MetricRequest(
                                "T2DM", null, "HIS_LIS", "FBG", "mmol/L",
                                7.0, "2026-99-99 99:99:99", "HIS", "DOCTOR", "{}"
                        )
                ),
                null,
                "BATCH-BAD-02"
        );

        IllegalArgumentException ex2 = assertThrows(IllegalArgumentException.class, () ->
                dataCenterService.commitBundle(badMeasuredAtBundle)
        );
        assertThat(ex2.getMessage()).contains("无效的时间格式").contains("measuredAt");
    }
}
