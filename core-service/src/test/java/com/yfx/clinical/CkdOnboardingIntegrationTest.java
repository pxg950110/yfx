package com.yfx.clinical;

import com.yfx.clinical.entity.AlertEvent;
import com.yfx.clinical.entity.DiseaseFeatureSnapshot;
import com.yfx.clinical.entity.DiseaseTemplate;
import com.yfx.clinical.entity.MetricCodeMapping;
import com.yfx.clinical.entity.MetricDefinition;
import com.yfx.clinical.entity.MetricRecord;
import com.yfx.clinical.entity.PatientEnrollment;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.entity.RawClinicalEvent;
import com.yfx.clinical.repository.AlertEventRepository;
import com.yfx.clinical.repository.DiseaseFeatureSnapshotRepository;
import com.yfx.clinical.repository.DiseaseTemplateRepository;
import com.yfx.clinical.repository.MetricCodeMappingRepository;
import com.yfx.clinical.repository.MetricDefinitionRepository;
import com.yfx.clinical.service.MetricIngestionService;
import com.yfx.clinical.service.PatientEnrollmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 慢性肾脏病 (CKD) 零代码接入全栈集成测试。
 *
 * <p>验证基于 V4 Flyway 数据库预置脚本接入第三专病 CKD，包含：
 * 1. 专病模板、指标定义 (egfr/uacr)、外部编码映射与随访计划模板预置正确性；
 * 2. 基于 ICD-10 (N18.3) 自动化筛查生成候选入组记录，并支持医生确诊激活入组；
 * 3. 异常指标 (egfr=24.0) 摄取、标准化归一、CRITICAL 级别同步预警与 HIGH 风险快照刷新。</p>
 *
 * @author yfx
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CkdOnboardingIntegrationTest {

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Autowired
    private MetricIngestionService ingestionService;

    @Autowired
    private DiseaseTemplateRepository diseaseTemplateRepo;

    @Autowired
    private MetricDefinitionRepository metricDefinitionRepo;

    @Autowired
    private MetricCodeMappingRepository metricCodeMappingRepo;

    @Autowired
    private AlertEventRepository alertRepo;

    @Autowired
    private DiseaseFeatureSnapshotRepository snapshotRepo;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("V4迁移应正确初始化CKD专病模板、核心指标定义、HIS外部编码映射与随访方案")
    void ckdDiseaseTemplateAndDefinitionsSeededFromV4Migration() {
        Optional<DiseaseTemplate> ckdOpt = diseaseTemplateRepo.findByCode("CKD");
        assertThat(ckdOpt).isPresent();
        DiseaseTemplate ckd = ckdOpt.get();
        assertThat(ckd.getName()).contains("慢性肾");
        assertThat(ckd.getSkillKey()).isEqualTo("disease-ckd");
        assertThat(ckd.getStatus()).isEqualTo(DiseaseTemplate.STATUS_ACTIVE);
        assertThat(ckd.getScreeningRulesJson()).contains("N18");

        Optional<MetricDefinition> egfrDefOpt = metricDefinitionRepo.findByDiseaseIdAndCode(ckd.getId(), "egfr");
        assertThat(egfrDefOpt).isPresent();
        MetricDefinition egfrDef = egfrDefOpt.get();
        assertThat(egfrDef.getWarnLow()).isEqualTo(60.0);
        assertThat(egfrDef.getCriticalLow()).isEqualTo(30.0);
        assertThat(egfrDef.getUnit()).isEqualTo("mL/min/1.73m2");

        Optional<MetricDefinition> uacrDefOpt = metricDefinitionRepo.findByDiseaseIdAndCode(ckd.getId(), "uacr");
        assertThat(uacrDefOpt).isPresent();
        MetricDefinition uacrDef = uacrDefOpt.get();
        assertThat(uacrDef.getWarnHigh()).isEqualTo(30.0);
        assertThat(uacrDef.getCriticalHigh()).isEqualTo(300.0);
        assertThat(uacrDef.getUnit()).isEqualTo("mg/g");

        Optional<MetricCodeMapping> egfrMapping = metricCodeMappingRepo.findBySourceSystemAndExternalCodeAndSourceUnit(
                "HIS_LIS", "EGFR", "mL/min/1.73m2");
        assertThat(egfrMapping).isPresent();
        assertThat(egfrMapping.get().getStandardMetricCode()).isEqualTo("egfr");

        Optional<MetricCodeMapping> uacrMapping = metricCodeMappingRepo.findBySourceSystemAndExternalCodeAndSourceUnit(
                "HIS_LIS", "UACR", "mg/g");
        assertThat(uacrMapping).isPresent();
        assertThat(uacrMapping.get().getStandardMetricCode()).isEqualTo("uacr");

        Integer planCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM clinical.followup_plan_template WHERE disease_id = ?",
                Integer.class,
                ckd.getId());
        assertThat(planCount).isNotNull();
        assertThat(planCount).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("诊断ICD-10为N18.3命中筛查生成CKD候选入组记录并支持确诊入组ACTIVE")
    void ckdPatientScreeningByIcd10AndActiveEnrollment() {
        PatientProfile patient = enrollmentService.createPatient(
                "P-CKD-001", "陈肾病", "M", LocalDate.of(1965, 4, 18), "13800000001", "{}");
        assertThat(patient.getId()).isNotNull();

        List<PatientEnrollment> candidates = enrollmentService.screenCandidateByIcd10(
                patient.getId(), "N18.3", "DOC-CKD-01");
        assertThat(candidates).hasSize(1);
        PatientEnrollment candidate = candidates.get(0);
        assertThat(candidate.getScreeningStatus()).isEqualTo(PatientEnrollment.STATUS_CANDIDATE);
        assertThat(candidate.getScreeningReason()).contains("N18.3");

        PatientEnrollment confirmed = enrollmentService.confirmEnrollment(
                candidate.getId(), "{\"target_egfr_min\":30.0,\"target_uacr_max\":30.0}");
        assertThat(confirmed.getScreeningStatus()).isEqualTo(PatientEnrollment.STATUS_ACTIVE);
        assertThat(confirmed.getCustomTargetsJson()).contains("target_egfr_min");
    }

    @Test
    @DisplayName("危急指标egfr=24.0摄取触发CRITICAL报警并更新特征快照风险等级为HIGH")
    void criticalEgfrMetricIngestionTriggersAlertAndHighRiskSnapshot() {
        PatientProfile patient = enrollmentService.createPatient(
                "P-CKD-002", "林重度肾衰", "F", LocalDate.of(1958, 9, 2), "13900000002", "{}");

        enrollmentService.enrollDirect(patient.getId(), "CKD", "DOC-CKD-02", "{}");

        RawClinicalEvent raw = ingestionService.recordRawEvent(
                "HIS_LIS", "EVT-CKD-201", patient.getPatientNo(), "LAB",
                "{\"code\":\"EGFR\",\"val\":24.0}", null);
        assertThat(raw.getId()).isNotNull();

        MetricRecord metric = ingestionService.commitEnrichedMetric(
                patient.getId(), "CKD", raw.getId(), "HIS_LIS", "EGFR", "mL/min/1.73m2",
                24.0, LocalDateTime.now(), "HIS_SYNC", "AGENT", "{\"test\":\"renal_panel\"}");

        assertThat(metric.getMetricCode()).isEqualTo("egfr");
        assertThat(metric.getValueNum()).isEqualTo(24.0);

        DiseaseTemplate ckd = diseaseTemplateRepo.findByCode("CKD").orElseThrow();
        List<AlertEvent> alerts = alertRepo.findByPatientIdAndDiseaseIdAndStatus(
                patient.getId(), ckd.getId(), AlertEvent.STATUS_PENDING);
        assertThat(alerts).hasSize(1);
        AlertEvent alert = alerts.get(0);
        assertThat(alert.getSeverity()).isEqualTo(AlertEvent.SEVERITY_CRITICAL);
        assertThat(alert.getMessage()).contains("24.0");

        Optional<DiseaseFeatureSnapshot> snapshotOpt = snapshotRepo.findByPatientIdAndDiseaseIdAndWindowDays(
                patient.getId(), ckd.getId(), DiseaseFeatureSnapshot.DEFAULT_WINDOW_DAYS);
        assertThat(snapshotOpt).isPresent();
        DiseaseFeatureSnapshot snapshot = snapshotOpt.get();
        assertThat(snapshot.getRiskLevel()).isEqualTo(DiseaseFeatureSnapshot.RISK_HIGH);
        assertThat(snapshot.getMetricsSummaryJson()).contains("egfr");
    }
}
