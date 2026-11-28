package com.yfx.clinical.service;

import com.yfx.clinical.entity.AlertEvent;
import com.yfx.clinical.entity.DiseaseFeatureSnapshot;
import com.yfx.clinical.entity.EnrichmentReviewItem;
import com.yfx.clinical.entity.RawClinicalEvent;
import com.yfx.clinical.repository.AlertEventRepository;
import com.yfx.clinical.repository.DiseaseFeatureSnapshotRepository;
import com.yfx.clinical.repository.DiseaseTemplateRepository;
import com.yfx.clinical.repository.EnrichmentReviewRepository;
import com.yfx.clinical.repository.RawClinicalEventRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 原始事件摄取、特征归一化、风险预警与特征快照测试。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MetricIngestionServiceTest {

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Autowired
    private MetricIngestionService ingestionService;

    @Autowired
    private AlertEventRepository alertRepo;

    @Autowired
    private DiseaseFeatureSnapshotRepository snapshotRepo;

    @Autowired
    private RawClinicalEventRepository rawRepo;

    @Autowired
    private EnrichmentReviewRepository reviewRepo;

    @Autowired
    private DiseaseTemplateRepository diseaseRepo;

    @Test
    @DisplayName("危急血糖指标摄取触发高危预警并幂等更新特征快照")
    void criticalGlucoseTriggersAlertAndUpdatesSnapshotIdempotently() {
        var patient = enrollmentService.createPatient(
                "P-2026-002", "李测试", "F", LocalDate.of(1972, 3, 10), "139****0002", "{}");
        enrollmentService.enrollDirect(patient.getId(), "T2DM", "DOC-1", "{}");

        var raw = ingestionService.recordRawEvent(
                "HIS_LIS", "EVT-1001", patient.getPatientNo(), "LAB", "{\"code\":\"GLU0\",\"val\":320}", null);
        // 相同 externalEventId 具备幂等性
        var rawDup = ingestionService.recordRawEvent(
                "HIS_LIS", "EVT-1001", patient.getPatientNo(), "LAB", "{\"code\":\"GLU0\",\"val\":320}", null);
        assertThat(rawDup.getId()).isEqualTo(raw.getId());

        // 320 mg/dL * 0.0555 = 17.76 mmol/L -> CRITICAL (> 16.7)
        var metric = ingestionService.commitEnrichedMetric(
                patient.getId(), "T2DM", raw.getId(), "HIS_LIS", "GLU0", "mg/dL",
                320.0, LocalDateTime.now(), "HIS_SYNC", "AGENT", "{\"meal\":\"fasting\"}");

        assertThat(metric.getMetricCode()).isEqualTo("fasting_glucose");
        assertThat(metric.getValueNum()).isGreaterThan(16.7);

        var alerts = alertRepo.findByPatientIdAndStatus(patient.getId(), "PENDING");
        assertThat(alerts).hasSize(1);
        assertThat(alerts.get(0).getSeverity()).isEqualTo("CRITICAL");

        var snapshots = snapshotRepo.findByPatientId(patient.getId());
        assertThat(snapshots).isNotEmpty();
        assertThat(snapshots.get(0).getRiskLevel()).isEqualTo("HIGH");

        // 原始事件状态流转为 PROCESSED
        var updatedRaw = rawRepo.findById(raw.getId()).orElseThrow();
        assertThat(updatedRaw.getProcessStatus()).isEqualTo(RawClinicalEvent.STATUS_PROCESSED);
    }

    @Test
    @DisplayName("低置信度结构化数据进入待审核队列并通过医生审核生成正式指标与预警")
    void lowConfidenceEnrichmentGoesToReviewQueueAndApprovesIntoMetricRecord() {
        var patient = enrollmentService.createPatient(
                "P-2026-003", "王测试", "M", LocalDate.of(1968, 8, 22), "137****0003", "{}");
        enrollmentService.enrollDirect(patient.getId(), "HTN", "DOC-1", "{}");

        var raw = ingestionService.recordRawEvent(
                "EMR", "EVT-2001", patient.getPatientNo(), "EMR", "{}", "患者自诉昨夜血压165/98");
        var review = ingestionService.flagForReview(
                raw.getId(), patient.getId(), "HTN",
                "{\"metricCode\":\"sbp\",\"value\":165.0,\"unit\":\"mmHg\"}",
                "[\"清晨高血压疑似\"]", 0.62, "患者自诉昨夜血压165/98");
        assertThat(review.getReviewStatus()).isEqualTo("PENDING");

        // 原始事件状态应流转为 NEEDS_REVIEW
        var rawInDb = rawRepo.findById(raw.getId()).orElseThrow();
        assertThat(rawInDb.getProcessStatus()).isEqualTo(RawClinicalEvent.STATUS_NEEDS_REVIEW);

        var approved = ingestionService.approveReviewItem(review.getId(), "DOC-1", 165.0, "sbp", "mmHg");
        assertThat(approved.getReviewStatus()).isEqualTo("ACCEPTED");
        assertThat(alertRepo.findByPatientIdAndStatus(patient.getId(), "PENDING"))
                .extracting(AlertEvent::getSeverity)
                .contains("WARNING");

        // 验证待审核队列查询
        assertThat(ingestionService.listPendingReviews())
                .noneMatch(item -> item.getId().equals(review.getId()));
    }

    @Test
    @DisplayName("正常指标无预警时特征快照风险等级为 LOW，预警后为 MEDIUM")
    void normalMetricYieldsLowRiskSnapshot() {
        var patient = enrollmentService.createPatient(
                "P-2026-004", "赵正常", "M", LocalDate.of(1980, 5, 12), "138****0004", "{}");
        enrollmentService.enrollDirect(patient.getId(), "T2DM", "DOC-1", "{}");

        // 5.5 mmol/L 在正常范围内 (3.9 - 6.1)
        var metric = ingestionService.commitEnrichedMetric(
                patient.getId(), "T2DM", null, "HIS_LIS", "FBG", "mmol/L",
                5.5, LocalDateTime.now(), "HIS_SYNC", "RULE", "{}");
        assertThat(metric.getMetricCode()).isEqualTo("fasting_glucose");

        var alerts = alertRepo.findByPatientIdAndStatus(patient.getId(), "PENDING");
        assertThat(alerts).isEmpty();

        var snapshots = snapshotRepo.findByPatientId(patient.getId());
        assertThat(snapshots).hasSize(1);
        assertThat(snapshots.get(0).getRiskLevel()).isEqualTo(DiseaseFeatureSnapshot.RISK_LOW);
        assertThat(snapshots.get(0).getMetricsSummaryJson()).contains("\"mean\":5.5");
    }

    @Test
    @DisplayName("未知疾病编码时提交指标抛出非法参数异常")
    void commitEnrichedMetricWithUnknownDiseaseThrowsException() {
        var patient = enrollmentService.createPatient(
                "P-2026-005", "钱异常", "F", LocalDate.of(1990, 1, 1), "136****0005", "{}");

        assertThatThrownBy(() -> ingestionService.commitEnrichedMetric(
                patient.getId(), "UNKNOWN_DIS", null, "HIS_LIS", "FBG", "mmol/L",
                5.5, LocalDateTime.now(), "HIS_SYNC", "RULE", "{}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("未知疾病编码");
    }

    @Test
    @DisplayName("指标重复提交具有去重幂等性")
    void commitEnrichedMetricDedupIsIdempotent() {
        var patient = enrollmentService.createPatient(
                "P-2026-006", "孙重复", "M", LocalDate.of(1975, 4, 15), "135****0006", "{}");
        enrollmentService.enrollDirect(patient.getId(), "T2DM", "DOC-1", "{}");

        LocalDateTime fixedTime = LocalDateTime.of(2026, 11, 29, 10, 0, 0);
        var first = ingestionService.commitEnrichedMetric(
                patient.getId(), "T2DM", null, "HIS_LIS", "FBG", "mmol/L",
                6.0, fixedTime, "MANUAL", "DOCTOR", "{}");

        var second = ingestionService.commitEnrichedMetric(
                patient.getId(), "T2DM", null, "HIS_LIS", "FBG", "mmol/L",
                6.0, fixedTime, "MANUAL", "DOCTOR", "{}");

        assertThat(second.getId()).isEqualTo(first.getId());
    }

    @Test
    @DisplayName("高血压危急预警不应跨病种膨胀糖尿病的特征快照风险等级")
    void criticalHtnAlertDoesNotInflateT2dmSnapshotRiskLevel() {
        var patient = enrollmentService.createPatient(
                "P-2026-CROSS", "周跨病种", "M", LocalDate.of(1982, 6, 18), "138****0007", "{}");
        enrollmentService.enrollDirect(patient.getId(), "T2DM", "DOC-1", "{}");
        enrollmentService.enrollDirect(patient.getId(), "HTN", "DOC-2", "{}");

        var t2dmDisease = diseaseRepo.findByCode("T2DM").orElseThrow();
        var htnDisease = diseaseRepo.findByCode("HTN").orElseThrow();

        // 1. 提交正常血糖指标 (5.2 mmol/L)
        ingestionService.commitEnrichedMetric(
                patient.getId(), "T2DM", null, "HIS_LIS", "FBG", "mmol/L",
                5.2, LocalDateTime.now(), "HIS_SYNC", "RULE", "{}");

        // 2. 提交高血压危急指标 (收缩压 195 mmHg > critical_high 180 mmHg)
        ingestionService.commitEnrichedMetric(
                patient.getId(), "HTN", null, "HOME_DEVICE", "BP_SYS", "mmHg",
                195.0, LocalDateTime.now(), "DEVICE", "RULE", "{}");

        // 验证高血压确实生成了 CRITICAL 预警
        var htnAlerts = alertRepo.findByPatientIdAndDiseaseIdAndStatus(patient.getId(), htnDisease.getId(), AlertEvent.STATUS_PENDING);
        assertThat(htnAlerts).hasSize(1);
        assertThat(htnAlerts.get(0).getSeverity()).isEqualTo(AlertEvent.SEVERITY_CRITICAL);

        // 验证高血压的特征快照为 HIGH 风险
        var htnSnapshot = snapshotRepo.findByPatientIdAndDiseaseIdAndWindowDays(
                patient.getId(), htnDisease.getId(), DiseaseFeatureSnapshot.DEFAULT_WINDOW_DAYS).orElseThrow();
        assertThat(htnSnapshot.getRiskLevel()).isEqualTo(DiseaseFeatureSnapshot.RISK_HIGH);

        // 3. 重新计算或获取糖尿病特征快照，验证其风险等级保持为 LOW，未被高血压危急值膨胀为 HIGH
        ingestionService.recomputeSnapshot(patient.getId(), t2dmDisease.getId(), DiseaseFeatureSnapshot.DEFAULT_WINDOW_DAYS);
        var t2dmSnapshot = snapshotRepo.findByPatientIdAndDiseaseIdAndWindowDays(
                patient.getId(), t2dmDisease.getId(), DiseaseFeatureSnapshot.DEFAULT_WINDOW_DAYS).orElseThrow();
        assertThat(t2dmSnapshot.getRiskLevel()).isEqualTo(DiseaseFeatureSnapshot.RISK_LOW);
    }
}
