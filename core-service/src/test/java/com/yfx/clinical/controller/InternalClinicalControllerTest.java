package com.yfx.clinical.controller;

import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.entity.InternalAccessAudit;
import com.yfx.clinical.entity.MetricRecord;
import com.yfx.clinical.entity.RawClinicalEvent;
import com.yfx.clinical.repository.DiseaseTemplateRepository;
import com.yfx.clinical.repository.InternalAccessAuditRepository;
import com.yfx.clinical.repository.MetricRecordRepository;
import com.yfx.clinical.repository.RawClinicalEventRepository;
import com.yfx.clinical.service.DataCenterService;
import com.yfx.clinical.service.PatientEnrollmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 内部脱敏临床数据网关接口集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class InternalClinicalControllerTest {

    private static final String HEADER_INTERNAL_TOKEN = "X-Internal-Service-Token";
    private static final String HEADER_ACTOR_ROLE = "X-Actor-Role";
    private static final String HEADER_ACTOR_ID = "X-Actor-Id";
    private static final String VALID_TOKEN = "test-internal-token";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Autowired
    private DataCenterService dataCenterService;

    @Autowired
    private RawClinicalEventRepository rawEventRepository;

    @Autowired
    private InternalAccessAuditRepository auditRepository;

    @Autowired
    private MetricRecordRepository metricRecordRepository;

    @Autowired
    private DiseaseTemplateRepository diseaseTemplateRepository;

    @Test
    @DisplayName("测试安全鉴权、角色隔离、跨患者越权拦截与PII脱敏")
    void rejectsMissingTokenAndPatientCrossAccessAndStripsPii() throws Exception {
        var p1 = enrollmentService.createPatient("P-INT-1", "机密姓名", "M", LocalDate.of(1975, 1, 1), "13800001111", "{}");
        var p2 = enrollmentService.createPatient("P-INT-2", "他人姓名", "F", LocalDate.of(1980, 1, 1), "13800002222", "{}");

        // 1. Missing token -> 401
        mockMvc.perform(get("/internal/v1/patients/" + p1.getPatientPseudoId() + "/summary"))
                .andExpect(status().isUnauthorized());

        // 2. Invalid token -> 401
        mockMvc.perform(get("/internal/v1/patients/" + p1.getPatientPseudoId() + "/summary")
                        .header(HEADER_INTERNAL_TOKEN, "invalid-token")
                        .header(HEADER_ACTOR_ROLE, "DOCTOR")
                        .header(HEADER_ACTOR_ID, "DOC-1"))
                .andExpect(status().isUnauthorized());

        // 3. Missing actor context -> 403
        mockMvc.perform(get("/internal/v1/patients/" + p1.getPatientPseudoId() + "/summary")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN))
                .andExpect(status().isForbidden());

        // 4. Patient accessing another patient -> 403
        mockMvc.perform(get("/internal/v1/patients/" + p2.getPatientPseudoId() + "/summary")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "PATIENT")
                        .header(HEADER_ACTOR_ID, String.valueOf(p1.getId())))
                .andExpect(status().isForbidden());

        // 5. Researcher reading clinical summary -> 403
        mockMvc.perform(get("/internal/v1/patients/" + p1.getPatientPseudoId() + "/summary")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "RESEARCHER")
                        .header(HEADER_ACTOR_ID, "RES-1"))
                .andExpect(status().isForbidden());

        // 6. Doctor accessing p1 -> 200 without PII fields
        mockMvc.perform(get("/internal/v1/patients/" + p1.getPatientPseudoId() + "/summary")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "DOCTOR")
                        .header(HEADER_ACTOR_ID, "DOC-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientPseudoId").value(p1.getPatientPseudoId()))
                .andExpect(jsonPath("$.name").doesNotExist())
                .andExpect(jsonPath("$.phoneMasked").doesNotExist())
                .andExpect(jsonPath("$.birthDate").doesNotExist())
                .andExpect(jsonPath("$.patientNo").doesNotExist())
                .andExpect(jsonPath("$.gender").value("M"))
                .andExpect(jsonPath("$.ageGroup").isNotEmpty());

        // 验证 getDeidentifiedSummary 的审计日志成功落库
        List<InternalAccessAudit> docAudits = auditRepository.findByActorId("DOC-1");
        assertThat(docAudits).isNotEmpty();
        InternalAccessAudit summaryAudit = docAudits.get(0);
        assertThat(summaryAudit.getActorRole()).isEqualTo("DOCTOR");
        assertThat(summaryAudit.getTargetPatientId()).isEqualTo(p1.getId());
        assertThat(summaryAudit.getEndpoint()).contains("/internal/v1/patients/");

        // 7. Patient accessing own summary -> 200
        mockMvc.perform(get("/internal/v1/patients/" + p1.getPatientPseudoId() + "/summary")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "PATIENT")
                        .header(HEADER_ACTOR_ID, String.valueOf(p1.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientPseudoId").value(p1.getPatientPseudoId()))
                .andExpect(jsonPath("$.name").doesNotExist());

        // 8. Patient cannot create intervention draft -> 403
        mockMvc.perform(post("/internal/v1/interventions/drafts")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "PATIENT")
                        .header(HEADER_ACTOR_ID, String.valueOf(p1.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientPseudoId\":\"" + p1.getPatientPseudoId() + "\",\"diseaseCode\":\"T2DM\",\"draftType\":\"FOLLOWUP\",\"contentJson\":\"{}\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("测试医生与系统创建干预草稿、待处理事件轮询、富化指标提交与标记审核")
    void testDraftCreationRawEventsAndEnrichmentWorkflows() throws Exception {
        var patient = enrollmentService.createPatient("P-INT-WORKFLOW", "李四", "F", LocalDate.of(1990, 5, 20), "13911112222", "{}");

        // 1. 医生成功创建干预草稿
        mockMvc.perform(post("/internal/v1/interventions/drafts")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "DOCTOR")
                        .header(HEADER_ACTOR_ID, "DOC-99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientPseudoId\":\"" + patient.getPatientPseudoId() + "\",\"diseaseCode\":\"T2DM\",\"draftType\":\"DIET\",\"contentJson\":\"{\\\"plan\\\":\\\"low_carb\\\"}\",\"citationsJson\":\"[\\\"GUIDELINE-2026\\\"]\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.patientId").value(patient.getId()))
                .andExpect(jsonPath("$.draftType").value("DIET"))
                .andExpect(jsonPath("$.status").value("DRAFT"));

        // 验证 createDraft 的审计日志包含正确的 target_patient_id
        List<InternalAccessAudit> draftAudits = auditRepository.findByActorId("DOC-99");
        assertThat(draftAudits).isNotEmpty();
        InternalAccessAudit draftAudit = draftAudits.get(0);
        assertThat(draftAudit.getActorRole()).isEqualTo("DOCTOR");
        assertThat(draftAudit.getTargetPatientId()).isEqualTo(patient.getId());
        assertThat(draftAudit.getEndpoint()).isEqualTo("/internal/v1/interventions/drafts");

        // 2. 系统角色成功创建干预草稿
        mockMvc.perform(post("/internal/v1/interventions/drafts")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "SYSTEM")
                        .header(HEADER_ACTOR_ID, "SYS-AGENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientPseudoId\":\"" + patient.getPatientPseudoId() + "\",\"diseaseCode\":\"T2DM\",\"draftType\":\"MEDICATION\",\"contentJson\":\"{\\\"med\\\":\\\"metformin\\\"}\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));

        // 3. 准备待处理原始事件
        RawClinicalEvent rawEvent = new RawClinicalEvent();
        rawEvent.setSourceSystem("LIS");
        rawEvent.setExternalEventId("EXT-INT-001");
        rawEvent.setPatientRef(patient.getPatientNo());
        rawEvent.setEventType("LAB");
        rawEvent.setPayloadJson("{\"glucose\":7.2}");
        rawEvent.setProcessStatus("RECEIVED");
        RawClinicalEvent savedRaw = rawEventRepository.save(rawEvent);

        // 4. 查询待处理原始事件
        mockMvc.perform(get("/internal/v1/raw-events/pending")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "SYSTEM")
                        .header(HEADER_ACTOR_ID, "SYS-AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        // 5. 提交富化指标
        mockMvc.perform(post("/internal/v1/enrichment/commit")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "SYSTEM")
                        .header(HEADER_ACTOR_ID, "SYS-AGENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rawEventId\":" + savedRaw.getId() + ",\"patientId\":" + patient.getId() + ",\"diseaseCode\":\"T2DM\",\"sourceSystem\":\"LIS\",\"externalCode\":\"GLU_FASTING\",\"sourceUnit\":\"mmol/L\",\"value\":7.2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metricCode").value("GLU_FASTING"))
                .andExpect(jsonPath("$.valueNum").value(7.2));

        // 6. 标记低置信度指标待人工审核
        mockMvc.perform(post("/internal/v1/enrichment/flag")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "SYSTEM")
                        .header(HEADER_ACTOR_ID, "SYS-AGENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rawEventId\":" + savedRaw.getId() + ",\"patientId\":" + patient.getId() + ",\"diseaseCode\":\"T2DM\",\"proposedPayloadJson\":\"{\\\"hba1c\\\":6.5}\",\"confidence\":0.65,\"evidenceExcerpt\":\"糖化血红蛋白约6.5%\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("PENDING"))
                .andExpect(jsonPath("$.confidence").value(0.65));

        // 7. 验证审计日志记录
        List<InternalAccessAudit> audits = auditRepository.findByActorId("SYS-AGENT");
        assertThat(audits).isNotEmpty();
    }

    @Test
    @DisplayName("测试 PATIENT 与 RESEARCHER 角色禁止访问待处理事件与富化接口 (403 Forbidden)")
    void testPatientAndResearcherRoleRestrictionsOnInternalEndpoints() throws Exception {
        var patient = enrollmentService.createPatient("P-INT-RESTRICT", "孙八", "M", LocalDate.of(1982, 10, 10), "13612345678", "{}");

        // 1. PATIENT 角色访问 /internal/v1/raw-events/pending -> 403
        mockMvc.perform(get("/internal/v1/raw-events/pending")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "PATIENT")
                        .header(HEADER_ACTOR_ID, String.valueOf(patient.getId())))
                .andExpect(status().isForbidden());

        // 2. RESEARCHER 角色访问 /internal/v1/raw-events/pending -> 403
        mockMvc.perform(get("/internal/v1/raw-events/pending")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "RESEARCHER")
                        .header(HEADER_ACTOR_ID, "RES-002"))
                .andExpect(status().isForbidden());

        // 3. PATIENT 角色调用 /internal/v1/enrichment/commit -> 403
        mockMvc.perform(post("/internal/v1/enrichment/commit")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "PATIENT")
                        .header(HEADER_ACTOR_ID, String.valueOf(patient.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":" + patient.getId() + ",\"diseaseCode\":\"T2DM\",\"externalCode\":\"GLU\",\"sourceUnit\":\"mmol/L\",\"value\":6.0}"))
                .andExpect(status().isForbidden());

        // 4. RESEARCHER 角色调用 /internal/v1/enrichment/commit -> 403
        mockMvc.perform(post("/internal/v1/enrichment/commit")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "RESEARCHER")
                        .header(HEADER_ACTOR_ID, "RES-002")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":" + patient.getId() + ",\"diseaseCode\":\"T2DM\",\"externalCode\":\"GLU\",\"sourceUnit\":\"mmol/L\",\"value\":6.0}"))
                .andExpect(status().isForbidden());

        // 5. PATIENT 角色调用 /internal/v1/enrichment/flag -> 403
        mockMvc.perform(post("/internal/v1/enrichment/flag")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "PATIENT")
                        .header(HEADER_ACTOR_ID, String.valueOf(patient.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":" + patient.getId() + ",\"diseaseCode\":\"T2DM\",\"proposedPayloadJson\":\"{}\",\"confidence\":0.5}"))
                .andExpect(status().isForbidden());

        // 6. RESEARCHER 角色调用 /internal/v1/enrichment/flag -> 403
        mockMvc.perform(post("/internal/v1/enrichment/flag")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "RESEARCHER")
                        .header(HEADER_ACTOR_ID, "RES-002")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":" + patient.getId() + ",\"diseaseCode\":\"T2DM\",\"proposedPayloadJson\":\"{}\",\"confidence\":0.5}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("测试脱敏摘要接口查询最近指标记录限制至多返回前20条")
    void testTop20RecentMetricsBoundedInSummary() throws Exception {
        var patient = enrollmentService.createPatient("P-TOP20", "指标限流", "F", LocalDate.of(1985, 2, 10), "13812348888", "{}");
        var disease = diseaseTemplateRepository.findByCode("T2DM").orElseThrow();

        // 插入 25 条指标记录，时间从 1 小时前至 25 小时前
        LocalDateTime baseTime = LocalDateTime.of(2026, 11, 29, 12, 0, 0);
        for (int i = 1; i <= 25; i++) {
            MetricRecord record = new MetricRecord();
            record.setPatientId(patient.getId());
            record.setDiseaseId(disease.getId());
            record.setMetricCode("fasting_glucose");
            record.setValueNum(5.0 + (i * 0.1));
            record.setUnit("mmol/L");
            record.setMeasuredAt(baseTime.minusHours(i));
            record.setSource("HIS_LIS");
            record.setProcessedBy("RULE");
            record.setDedupKey("DEDUP-TOP20-" + i);
            metricRecordRepository.save(record);
        }

        // 查询脱敏摘要，验证 recentMetrics 严格受限为前 20 条，且按测量时间降序排序
        mockMvc.perform(get("/internal/v1/patients/" + patient.getPatientPseudoId() + "/summary")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "DOCTOR")
                        .header(HEADER_ACTOR_ID, "DOC-CHIEF"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recentMetrics", hasSize(20)))
                .andExpect(jsonPath("$.recentMetrics[0].measuredAt").value("2026-11-29T11:00:00"));
    }

    @Test
    @DisplayName("测试脱敏摘要接口确保就诊、诊断、用药、报告及文书中的内部patientId均被抹除不可见")
    void testDeidentifiedSummaryStripsPatientIdFromAllChildCollections() throws Exception {
        var patient = enrollmentService.createPatient("P-INT-DEID-CHILD", "脱敏明细", "M", LocalDate.of(1985, 5, 5), "13800005555", "{}");

        CommitClinicalBundleRequest bundle = new CommitClinicalBundleRequest(
                patient.getId(),
                patient.getPatientPseudoId(),
                new CommitClinicalBundleRequest.EncounterRequest(
                        "ENC-DEID-01", "OUTPATIENT", "内分泌科", "张医生",
                        "2026-11-29T10:00:00", null, "常规随访", null
                ),
                List.of(
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "E11.9", "2型糖尿病", "PRIMARY",
                                "2026-11-29T10:10:00", "CONFIRMED", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.MedicationRequest(
                                "格华止", "二甲双胍片", "0.5g", "Bid", "口服",
                                "2026-11-29", null, "ACTIVE", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.LabReportRequest(
                                "LAB", "生化检验单", "血糖轻度升高", "[]",
                                "2026-11-29T10:20:00", "NORMAL", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                                "OUTPATIENT_NOTE", "随访病历", "患者常规复诊，各项指标基本平稳...",
                                "{}", "2026-11-29T10:15:00", null
                        )
                ),
                List.of(),
                null,
                "BATCH-DEID-01"
        );
        dataCenterService.commitBundle(bundle);

        mockMvc.perform(get("/internal/v1/patients/" + patient.getPatientPseudoId() + "/summary")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "DOCTOR")
                        .header(HEADER_ACTOR_ID, "DOC-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.encounters[0].patientId").doesNotExist())
                .andExpect(jsonPath("$.encounters[0].attendingDoctor").doesNotExist())
                .andExpect(jsonPath("$.diagnoses[0].patientId").doesNotExist())
                .andExpect(jsonPath("$.medications[0].patientId").doesNotExist())
                .andExpect(jsonPath("$.recentReports[0].patientId").doesNotExist())
                .andExpect(jsonPath("$.clinicalNoteSummaries[0].patientId").doesNotExist());
    }
}
