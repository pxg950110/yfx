package com.yfx.clinical.service;

import com.yfx.clinical.entity.PatientEnrollment;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.entity.ResearchAuditLog;
import com.yfx.clinical.entity.ResearchCrfRecord;
import com.yfx.clinical.entity.ResearchProject;
import com.yfx.clinical.entity.ResearchSubject;
import com.yfx.clinical.repository.PatientEnrollmentRepository;
import com.yfx.clinical.repository.ResearchAuditLogRepository;
import com.yfx.clinical.repository.ResearchCrfRecordRepository;
import com.yfx.clinical.repository.ResearchSubjectRepository;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 临床科研核心业务服务集成测试。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ResearchServiceTest {

    @Autowired
    private ResearchService researchService;

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Autowired
    private PatientEnrollmentRepository enrollmentRepo;

    @Autowired
    private MetricIngestionService ingestionService;

    @Autowired
    private ResearchSubjectRepository subjectRepo;

    @Autowired
    private ResearchCrfRecordRepository crfRepo;

    @Autowired
    private ResearchAuditLogRepository auditRepo;

    @Test
    @DisplayName("测试科研立项IRB校验、队列自动化筛选、CRF基线对齐以及脱敏矩阵导出核心闭环")
    void requiresIrbAndScreensCohortAndExportsWithoutPii() {
        assertThatThrownBy(() -> researchService.createProject(
                "No IRB Study", "T2DM", "DOC-1", "   ", "COHORT", "{}"))
                .isInstanceOf(IllegalArgumentException.class);

        PatientProfile p1 = enrollmentService.createPatient("P-RES-1", "绝密患者甲", "M", LocalDate.of(1970, 4, 1), "13500001111", "{}");
        enrollmentService.enrollDirect(p1.getId(), "T2DM", "DOC-1", "{}");
        ingestionService.commitEnrichedMetric(p1.getId(), "T2DM", null, "CLINICAL_UI", "hba1c", "%", 8.6,
                LocalDateTime.now(), "MANUAL", "DOCTOR", "{}");

        PatientProfile p2 = enrollmentService.createPatient("P-RES-2", "绝密患者乙", "F", LocalDate.of(2005, 4, 1), "13500002222", "{}");
        enrollmentService.enrollDirect(p2.getId(), "T2DM", "DOC-1", "{}");
        ingestionService.commitEnrichedMetric(p2.getId(), "T2DM", null, "CLINICAL_UI", "hba1c", "%", 6.2,
                LocalDateTime.now(), "MANUAL", "DOCTOR", "{}");

        ResearchProject project = researchService.createProject(
                "T2DM强化管理队列", "T2DM", "DOC-1", "IRB-2026-088", "COHORT",
                "{\"minAge\":40,\"maxAge\":75,\"metricCode\":\"hba1c\",\"minMetricValue\":7.5}");

        List<ResearchSubject> subjects = researchService.screenCohort(project.getId(), "DOC-1");
        assertThat(subjects).hasSize(1);
        assertThat(subjects.get(0).getSubjectCode()).isEqualTo("SUBJ-0001");

        researchService.alignBaselineCrf(project.getId(), "DOC-1");
        List<Map<String, Object>> exported = researchService.exportDeidentifiedMatrix(project.getId(), "DOC-1");
        assertThat(exported).hasSize(1);
        Map<String, Object> row = exported.get(0);
        assertThat(row.get("subjectCode")).isEqualTo("SUBJ-0001");
        assertThat(row).doesNotContainKeys("name", "patientNo", "phoneMasked", "birthDate", "patientId");
        assertThat(auditRepo.findByProjectId(project.getId())).hasSizeGreaterThanOrEqualTo(3);
    }

    @Test
    @DisplayName("测试科研立项参数校验：空伦理号、空疾病编码、未知疾病编码均应抛出异常")
    void createProjectValidations() {
        // 1. null 或 blank IRB
        assertThatThrownBy(() -> researchService.createProject("项目1", "T2DM", "DOC-1", null, "COHORT", "{}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("IRB");

        assertThatThrownBy(() -> researchService.createProject("项目1", "T2DM", "DOC-1", "   ", "COHORT", "{}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("IRB");

        // 2. null 或 blank diseaseCode
        assertThatThrownBy(() -> researchService.createProject("项目2", null, "DOC-1", "IRB-100", "COHORT", "{}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Disease code");

        // 3. 未知疾病编码
        assertThatThrownBy(() -> researchService.createProject("项目3", "UNKNOWN_DISEASE_XYZ", "DOC-1", "IRB-100", "COHORT", "{}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown disease");

        // 4. 正常创建且查询列表
        ResearchProject created = researchService.createProject("合规项目", "T2DM", "DOC-1", "IRB-100", "RCT", null);
        assertThat(created.getId()).isNotNull();
        assertThat(created.getStatus()).isEqualTo(ResearchProject.STATUS_ACTIVE);
        assertThat(created.getCriteriaJson()).isEqualTo(ResearchProject.DEFAULT_CRITERIA_JSON);

        List<ResearchProject> list = researchService.listProjects();
        assertThat(list).extracting(ResearchProject::getId).contains(created.getId());
    }

    @Test
    @DisplayName("测试受试者队列筛选幂等性与去重，以及不存在项目异常抛出")
    void screenCohortDedupAndMissingProject() {
        assertThatThrownBy(() -> researchService.screenCohort(999999L, "DOC-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Project not found");

        PatientProfile p = enrollmentService.createPatient("P-RES-DEDUP", "去重受试者", "M", LocalDate.of(1972, 1, 1), "13511112222", "{}");
        enrollmentService.enrollDirect(p.getId(), "T2DM", "DOC-1", "{}");
        ingestionService.commitEnrichedMetric(p.getId(), "T2DM", null, "CLINICAL_UI", "hba1c", "%", 9.0,
                LocalDateTime.now(), "MANUAL", "DOCTOR", "{}");

        ResearchProject project = researchService.createProject(
                "去重测试项目", "T2DM", "DOC-1", "IRB-DEDUP-01", "COHORT",
                "{\"minAge\":30,\"maxAge\":70,\"metricCode\":\"hba1c\",\"minMetricValue\":7.0}");

        // 首次筛选纳入 1 人
        List<ResearchSubject> round1 = researchService.screenCohort(project.getId(), "DOC-1");
        assertThat(round1).hasSize(1);
        assertThat(round1.get(0).getSubjectCode()).isEqualTo("SUBJ-0001");

        // 再次筛选不应重复添加
        List<ResearchSubject> round2 = researchService.screenCohort(project.getId(), "DOC-1");
        assertThat(round2).isEmpty();

        // 数据库受试者总数仍为 1
        assertThat(subjectRepo.findByProjectId(project.getId())).hasSize(1);
    }

    @Test
    @DisplayName("测试基线CRF对齐多次执行具有幂等更新特性")
    void alignBaselineCrfIdempotency() {
        PatientProfile p = enrollmentService.createPatient("P-RES-CRF", "CRF患者", "F", LocalDate.of(1985, 3, 15), "13533334444", "{}");
        enrollmentService.enrollDirect(p.getId(), "T2DM", "DOC-1", "{}");
        ingestionService.commitEnrichedMetric(p.getId(), "T2DM", null, "CLINICAL_UI", "fpg", "mmol/L", 7.8,
                LocalDateTime.now(), "MANUAL", "DOCTOR", "{}");

        ResearchProject project = researchService.createProject(
                "CRF对齐项目", "T2DM", "DOC-1", "IRB-CRF-01", "COHORT", "{}");

        researchService.screenCohort(project.getId(), "DOC-1");

        // 首次对齐
        List<ResearchCrfRecord> firstAlign = researchService.alignBaselineCrf(project.getId(), "DOC-1");
        assertThat(firstAlign).hasSize(1);
        assertThat(firstAlign.get(0).getVisitCode()).isEqualTo(ResearchService.VISIT_BASELINE);
        assertThat(firstAlign.get(0).getValuesJson()).contains("fpg").contains("gender");

        // 再次对齐更新已存在的记录，不应产生重复记录
        List<ResearchCrfRecord> secondAlign = researchService.alignBaselineCrf(project.getId(), "DOC-1");
        assertThat(secondAlign).hasSize(1);
        assertThat(crfRepo.findByProjectId(project.getId())).hasSize(1);
    }

    @Test
    @DisplayName("测试合规审计日志完整性记录")
    void auditLogVerification() {
        ResearchProject project = researchService.createProject(
                "审计验证项目", "T2DM", "DOC-AUDIT", "IRB-AUDIT-01", "COHORT", "{}");

        researchService.screenCohort(project.getId(), "DOC-AUDIT");
        researchService.alignBaselineCrf(project.getId(), "DOC-AUDIT");
        researchService.exportDeidentifiedMatrix(project.getId(), "DOC-AUDIT");

        List<ResearchAuditLog> logs = auditRepo.findByProjectId(project.getId());
        assertThat(logs).hasSize(3);
        assertThat(logs).extracting(ResearchAuditLog::getAction)
                .containsExactlyInAnyOrder(
                        ResearchService.ACTION_SCREEN,
                        ResearchService.ACTION_BUILD_CRF,
                        ResearchService.ACTION_EXPORT
                );
        assertThat(logs).allMatch(l -> "DOC-AUDIT".equals(l.getActorId()));
    }

    @Test
    @DisplayName("测试所有审计相关写操作对空或空白 actorId 的合法性校验拦截")
    void rejectsNullOrBlankActorId() {
        ResearchProject project = researchService.createProject(
                "校验测试项目", "T2DM", "DOC-VALIDATE", "IRB-VAL-01", "COHORT", "{}");

        // 1. screenCohort 校验
        assertThatThrownBy(() -> researchService.screenCohort(project.getId(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Actor ID");
        assertThatThrownBy(() -> researchService.screenCohort(project.getId(), "   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Actor ID");

        // 2. alignBaselineCrf 校验
        assertThatThrownBy(() -> researchService.alignBaselineCrf(project.getId(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Actor ID");
        assertThatThrownBy(() -> researchService.alignBaselineCrf(project.getId(), "   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Actor ID");

        // 3. exportDeidentifiedMatrix 校验
        assertThatThrownBy(() -> researchService.exportDeidentifiedMatrix(project.getId(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Actor ID");
        assertThatThrownBy(() -> researchService.exportDeidentifiedMatrix(project.getId(), "   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Actor ID");
    }

    @Test
    @DisplayName("测试批量队列筛选：精准过滤专病未入组、待确认候选人、疾病不匹配、年龄不合、指标不达标的各类患者")
    void batchCohortScreeningAcrossDifferentEnrollments() {
        // Patient A: T2DM 已入组 (ACTIVE), 年龄50岁 (符合 40-75), hba1c 8.0 (符合 >= 7.5) -> 应纳入
        PatientProfile pA = enrollmentService.createPatient("P-BATCH-A", "符合患者A", "M", LocalDate.of(1976, 5, 1), "13800000001", "{}");
        enrollmentService.enrollDirect(pA.getId(), "T2DM", "DOC-1", "{}");
        ingestionService.commitEnrichedMetric(pA.getId(), "T2DM", null, "UI", "hba1c", "%", 8.0, LocalDateTime.now(), "MANUAL", "DOC", "{}");

        // Patient B: T2DM 待确认 (CANDIDATE, 非 ACTIVE) -> 不应纳入
        PatientProfile pB = enrollmentService.createPatient("P-BATCH-B", "候选人B", "F", LocalDate.of(1976, 5, 1), "13800000002", "{}");
        enrollmentService.screenCandidateByIcd10(pB.getId(), "E11.9", "DOC-1");
        ingestionService.commitEnrichedMetric(pB.getId(), "T2DM", null, "UI", "hba1c", "%", 8.0, LocalDateTime.now(), "MANUAL", "DOC", "{}");

        // Patient C: HTN (不同疾病已入组 ACTIVE) -> 不应纳入
        PatientProfile pC = enrollmentService.createPatient("P-BATCH-C", "高血压患者C", "M", LocalDate.of(1976, 5, 1), "13800000003", "{}");
        enrollmentService.enrollDirect(pC.getId(), "HTN", "DOC-1", "{}");
        ingestionService.commitEnrichedMetric(pC.getId(), "HTN", null, "UI", "hba1c", "%", 8.0, LocalDateTime.now(), "MANUAL", "DOC", "{}");

        // Patient D: 未入组任何疾病 -> 不应纳入
        enrollmentService.createPatient("P-BATCH-D", "无专病患者D", "M", LocalDate.of(1976, 5, 1), "13800000004", "{}");

        // Patient E: T2DM 已入组 (ACTIVE), 年龄22岁 (超出 40-75) -> 不应纳入
        PatientProfile pE = enrollmentService.createPatient("P-BATCH-E", "年轻患者E", "F", LocalDate.of(2004, 5, 1), "13800000005", "{}");
        enrollmentService.enrollDirect(pE.getId(), "T2DM", "DOC-1", "{}");
        ingestionService.commitEnrichedMetric(pE.getId(), "T2DM", null, "UI", "hba1c", "%", 8.5, LocalDateTime.now(), "MANUAL", "DOC", "{}");

        // Patient F: T2DM 已入组 (ACTIVE), 年龄50岁, hba1c 6.5 (低于 7.5) -> 不应纳入
        PatientProfile pF = enrollmentService.createPatient("P-BATCH-F", "低HbA1c患者F", "M", LocalDate.of(1976, 5, 1), "13800000006", "{}");
        enrollmentService.enrollDirect(pF.getId(), "T2DM", "DOC-1", "{}");
        ingestionService.commitEnrichedMetric(pF.getId(), "T2DM", null, "UI", "hba1c", "%", 6.5, LocalDateTime.now(), "MANUAL", "DOC", "{}");

        // Patient G: T2DM 已入组 (ACTIVE), 年龄62岁 (符合 40-75), hba1c 9.5 (符合 >= 7.5) -> 应纳入
        PatientProfile pG = enrollmentService.createPatient("P-BATCH-G", "符合患者G", "F", LocalDate.of(1964, 5, 1), "13800000007", "{}");
        enrollmentService.enrollDirect(pG.getId(), "T2DM", "DOC-1", "{}");
        ingestionService.commitEnrichedMetric(pG.getId(), "T2DM", null, "UI", "hba1c", "%", 9.5, LocalDateTime.now(), "MANUAL", "DOC", "{}");

        ResearchProject project = researchService.createProject(
                "批量纳排测试项目", "T2DM", "DOC-BATCH", "IRB-BATCH-01", "COHORT",
                "{\"minAge\":40,\"maxAge\":75,\"metricCode\":\"hba1c\",\"minMetricValue\":7.5}"
        );

        List<ResearchSubject> subjects = researchService.screenCohort(project.getId(), "DOC-BATCH");

        // 仅 Patient A 与 Patient G 成功纳入
        assertThat(subjects).hasSize(2);
        assertThat(subjects).extracting(ResearchSubject::getPatientId)
                .containsExactlyInAnyOrder(pA.getId(), pG.getId());
        assertThat(subjects).extracting(ResearchSubject::getSubjectCode)
                .containsExactlyInAnyOrder("SUBJ-0001", "SUBJ-0002");
    }
}
