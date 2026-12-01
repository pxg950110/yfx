package com.yfx.clinical.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.dto.CreateConnectorRequest;
import com.yfx.clinical.dto.SyntheticFactoryRequest;
import com.yfx.clinical.entity.PatientProfile;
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

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 医疗 AI 数据中心及全维接口集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class DataCenterControllerTest {

    private static final String HEADER_ACTOR_ROLE = "X-Actor-Role";
    private static final String HEADER_ACTOR_ID = "X-Actor-Id";
    private static final String DOCTOR_ROLE = "DOCTOR";
    private static final String DOCTOR_ID = "DOC-DC-01";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Autowired
    private DataCenterService dataCenterService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("测试数据中心概览、质量大盘与患者档案查询接口")
    void testDataCenterOverviewQualityAndDossierEndpoints() throws Exception {
        PatientProfile patient = enrollmentService.createPatient(
                "P-DCCONTROL-1", "孙大盘", "M", LocalDate.of(1988, 8, 8), "13800008888", "{}"
        );

        // 1. GET /api/clinical/v1/datacenter/overview -> 200
        mockMvc.perform(get("/api/clinical/v1/datacenter/overview")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPatients", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.averageQualityScore").isNumber());

        // 2. GET /api/clinical/v1/datacenter/quality -> 200
        mockMvc.perform(get("/api/clinical/v1/datacenter/quality")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        // 3. GET /api/clinical/v1/patients/{patientId}/dossier -> 200
        mockMvc.perform(get("/api/clinical/v1/patients/" + patient.getId() + "/dossier")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patient.id").value(patient.getId()))
                .andExpect(jsonPath("$.quality.score").isNumber())
                .andExpect(jsonPath("$.encounters").isArray())
                .andExpect(jsonPath("$.diagnoses").isArray())
                .andExpect(jsonPath("$.medications").isArray());

        // 4. GET dossier for non-existent patient -> 404
        mockMvc.perform(get("/api/clinical/v1/patients/99999999/dossier")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("测试数据中心连接器与批次台账端点")
    void testDataCenterConnectorsAndBatchesEndpoints() throws Exception {
        // 1. POST /api/clinical/v1/datacenter/connectors 创建连接器
        CreateConnectorRequest createReq = new CreateConnectorRequest(
                "API-TEST-CONN",
                "HIS_DB_VIEW",
                "mock://his-view"
        );
        String createJson = objectMapper.writeValueAsString(createReq);

        String connRespJson = mockMvc.perform(post("/api/clinical/v1/datacenter/connectors")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("API-TEST-CONN"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andReturn().getResponse().getContentAsString();

        Long connId = objectMapper.readTree(connRespJson).get("id").asLong();

        // 2. GET /api/clinical/v1/datacenter/connectors 列表
        mockMvc.perform(get("/api/clinical/v1/datacenter/connectors")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))));

        // 3. POST /api/clinical/v1/datacenter/connectors/{id}/test 连通性测试
        mockMvc.perform(post("/api/clinical/v1/datacenter/connectors/" + connId + "/test")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));

        // 4. POST /api/clinical/v1/datacenter/connectors/{id}/sync 触发同步
        mockMvc.perform(post("/api/clinical/v1/datacenter/connectors/" + connId + "/sync")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.batchNo").isString());

        // 5. PATCH /api/clinical/v1/datacenter/connectors/{id}/toggle 切换状态
        mockMvc.perform(patch("/api/clinical/v1/datacenter/connectors/" + connId + "/toggle")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        // 6. GET /api/clinical/v1/datacenter/batches
        mockMvc.perform(get("/api/clinical/v1/datacenter/batches")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))));
    }

    @Test
    @DisplayName("测试 /datacenter/synthetic-factory 仿真数据工厂生成接口")
    void testSyntheticFactoryEndpoint() throws Exception {
        SyntheticFactoryRequest factoryReq = new SyntheticFactoryRequest(2, null, 30, true);
        String reqJson = objectMapper.writeValueAsString(factoryReq);

        mockMvc.perform(post("/api/clinical/v1/datacenter/synthetic-factory")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reqJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientsCreated").value(2))
                .andExpect(jsonPath("$.encountersCreated").value(greaterThanOrEqualTo(4)))
                .andExpect(jsonPath("$.averageQualityScore").value(greaterThanOrEqualTo(95.0)));
    }

    @Test
    @DisplayName("测试 /datacenter/** 全部端点角色安全门禁：缺失角色、PATIENT 与 RESEARCHER 返回 403，DOCTOR 与 SYSTEM 放行")
    void testDataCenterRoleGatingRejectsUnauthorizedRoles() throws Exception {
        // 1. 缺失角色 -> 403
        mockMvc.perform(get("/api/clinical/v1/datacenter/overview"))
                .andExpect(status().isForbidden());

        // 2. PATIENT 角色访问概览 -> 403
        mockMvc.perform(get("/api/clinical/v1/datacenter/overview")
                        .header(HEADER_ACTOR_ROLE, "PATIENT")
                        .header(HEADER_ACTOR_ID, "P-1"))
                .andExpect(status().isForbidden());

        // 3. RESEARCHER 角色访问质量大盘 -> 403
        mockMvc.perform(get("/api/clinical/v1/datacenter/quality")
                        .header(HEADER_ACTOR_ROLE, "RESEARCHER")
                        .header(HEADER_ACTOR_ID, "RES-1"))
                .andExpect(status().isForbidden());

        // 4. 缺失角色创建连接器 -> 403
        CreateConnectorRequest createReq = new CreateConnectorRequest(
                "API-SEC-REJECT-CONN",
                "HIS_DB_VIEW",
                "mock://his-view"
        );
        mockMvc.perform(post("/api/clinical/v1/datacenter/connectors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isForbidden());

        // 5. PATIENT 角色访问批次台账 -> 403
        mockMvc.perform(get("/api/clinical/v1/datacenter/batches")
                        .header(HEADER_ACTOR_ROLE, "PATIENT")
                        .header(HEADER_ACTOR_ID, "P-1"))
                .andExpect(status().isForbidden());

        // 6. RESEARCHER 角色触发仿真工厂 -> 403
        mockMvc.perform(post("/api/clinical/v1/datacenter/synthetic-factory")
                        .header(HEADER_ACTOR_ROLE, "RESEARCHER")
                        .header(HEADER_ACTOR_ID, "RES-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        // 7. PATIENT 角色访问患者全维档案 -> 403
        mockMvc.perform(get("/api/clinical/v1/patients/1/dossier")
                        .header(HEADER_ACTOR_ROLE, "PATIENT")
                        .header(HEADER_ACTOR_ID, "P-1"))
                .andExpect(status().isForbidden());

        // 8. RESEARCHER 角色测试连接器 -> 403
        mockMvc.perform(post("/api/clinical/v1/datacenter/connectors/1/test")
                        .header(HEADER_ACTOR_ROLE, "RESEARCHER")
                        .header(HEADER_ACTOR_ID, "RES-1"))
                .andExpect(status().isForbidden());

        // 9. RESEARCHER 角色同步连接器 -> 403
        mockMvc.perform(post("/api/clinical/v1/datacenter/connectors/1/sync")
                        .header(HEADER_ACTOR_ROLE, "RESEARCHER")
                        .header(HEADER_ACTOR_ID, "RES-1"))
                .andExpect(status().isForbidden());

        // 10. PATIENT 角色切换连接器 -> 403
        mockMvc.perform(patch("/api/clinical/v1/datacenter/connectors/1/toggle")
                        .header(HEADER_ACTOR_ROLE, "PATIENT")
                        .header(HEADER_ACTOR_ID, "P-1"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("测试 DOCTOR 与 SYSTEM 角色访问数据中心连接器写操作端点放行")
    void testDataCenterDoctorAndSystemRolesAllowed() throws Exception {
        CreateConnectorRequest createReq = new CreateConnectorRequest(
                "API-SEC-ALLOW-CONN",
                "HIS_DB_VIEW",
                "mock://his-view"
        );
        String createJson = objectMapper.writeValueAsString(createReq);

        // 1. DOCTOR 创建连接器 -> 200
        String connRespJson = mockMvc.perform(post("/api/clinical/v1/datacenter/connectors")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber())
                .andReturn().getResponse().getContentAsString();

        Long connId = objectMapper.readTree(connRespJson).get("id").asLong();

        // 2. SYSTEM 角色连通性测试 -> 200
        mockMvc.perform(post("/api/clinical/v1/datacenter/connectors/" + connId + "/test")
                        .header(HEADER_ACTOR_ROLE, "SYSTEM")
                        .header(HEADER_ACTOR_ID, "SYS-AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));

        // 3. SYSTEM 角色同步连接器 -> 200
        mockMvc.perform(post("/api/clinical/v1/datacenter/connectors/" + connId + "/sync")
                        .header(HEADER_ACTOR_ROLE, "SYSTEM")
                        .header(HEADER_ACTOR_ID, "SYS-AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    @DisplayName("测试 /internal/v1/datacenter/commit-bundle 鉴权、角色权限隔离与原子写入")
    void testCommitBundleSecurityAndExecution() throws Exception {
        PatientProfile patient = enrollmentService.createPatient(
                "P-DCCONTROL-2", "周安全", "F", LocalDate.of(1992, 4, 12), "13700002222", "{}"
        );

        CommitClinicalBundleRequest bundle = new CommitClinicalBundleRequest(
                patient.getId(),
                patient.getPatientPseudoId(),
                new CommitClinicalBundleRequest.EncounterRequest(
                        "ENC-SEC-01", "OUTPATIENT", "内分泌科", "吴医生",
                        LocalDateTime.of(2026, 11, 29, 8, 30),
                        null, "常规门诊随访", null
                ),
                List.of(
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "E11.9", "2型糖尿病", "PRIMARY",
                                LocalDateTime.of(2026, 11, 29, 8, 45), "CONFIRMED", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.MedicationRequest(
                                "格华止", "二甲双胍片", "0.5g", "Bid", "口服",
                                LocalDate.of(2026, 11, 29), null, "ACTIVE", null
                        )
                ),
                List.of(),
                List.of(),
                List.of(),
                null,
                "BATCH-SEC-01"
        );

        String bundleJson = objectMapper.writeValueAsString(bundle);
        String HEADER_INTERNAL_TOKEN = "X-Internal-Service-Token";
        String VALID_TOKEN = "test-internal-token";

        // 1. 无令牌 -> 401
        mockMvc.perform(post("/internal/v1/datacenter/commit-bundle")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bundleJson))
                .andExpect(status().isUnauthorized());

        // 2. 错误令牌 -> 401
        mockMvc.perform(post("/internal/v1/datacenter/commit-bundle")
                        .header(HEADER_INTERNAL_TOKEN, "bad-token")
                        .header(HEADER_ACTOR_ROLE, "DOCTOR")
                        .header(HEADER_ACTOR_ID, "DOC-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bundleJson))
                .andExpect(status().isUnauthorized());

        // 3. PATIENT 角色访问 -> 403
        mockMvc.perform(post("/internal/v1/datacenter/commit-bundle")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "PATIENT")
                        .header(HEADER_ACTOR_ID, String.valueOf(patient.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bundleJson))
                .andExpect(status().isForbidden());

        // 4. RESEARCHER 角色访问 -> 403
        mockMvc.perform(post("/internal/v1/datacenter/commit-bundle")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "RESEARCHER")
                        .header(HEADER_ACTOR_ID, "RES-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bundleJson))
                .andExpect(status().isForbidden());

        // 5. DOCTOR 角色提交 -> 200
        mockMvc.perform(post("/internal/v1/datacenter/commit-bundle")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "DOCTOR")
                        .header(HEADER_ACTOR_ID, "DOC-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bundleJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.patientId").value(patient.getId()))
                .andExpect(jsonPath("$.diagnosesCount").value(1))
                .andExpect(jsonPath("$.medicationsCount").value(1));

        // 6. SYSTEM 角色提交 -> 200
        mockMvc.perform(post("/internal/v1/datacenter/commit-bundle")
                        .header(HEADER_INTERNAL_TOKEN, VALID_TOKEN)
                        .header(HEADER_ACTOR_ROLE, "SYSTEM")
                        .header(HEADER_ACTOR_ID, "SYS-AGENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bundleJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @DisplayName("测试扩展后的脱敏摘要接口返回全维数据域且不泄露 PII 与 AI 结构化 JSON")
    void testDeidentifiedSummaryContainsFullDomainWithoutPii() throws Exception {
        PatientProfile p = enrollmentService.createPatient(
                "P-DCCONTROL-3", "赵脱敏", "F", LocalDate.of(1982, 6, 18), "13600003333", "{}"
        );

        CommitClinicalBundleRequest bundle = new CommitClinicalBundleRequest(
                p.getId(),
                p.getPatientPseudoId(),
                new CommitClinicalBundleRequest.EncounterRequest(
                        "ENC-SUM-01", "OUTPATIENT", "心内科", "钱医生",
                        LocalDateTime.of(2026, 11, 29, 10, 0),
                        null, "胸闷心悸就诊", null
                ),
                List.of(
                        new CommitClinicalBundleRequest.DiagnosisRequest(
                                "I10", "原发性高血压", "PRIMARY",
                                LocalDateTime.of(2026, 11, 29, 10, 15), "CONFIRMED", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.MedicationRequest(
                                "络活喜", "苯磺酸氨氯地平片", "5mg", "Qd", "口服",
                                LocalDate.of(2026, 11, 29), null, "ACTIVE", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.LabReportRequest(
                                "ECG", "常规心电图报告", "窦性心律，正常心电图", "[]",
                                LocalDateTime.of(2026, 11, 29, 10, 30), "NORMAL", null
                        )
                ),
                List.of(
                        new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                                "OUTPATIENT_NOTE", "心内门诊病历", "患者自觉胸闷，测血压偏高，近期伴睡眠质量下降，建议低盐低脂饮食配合规律服药。".repeat(10),
                                "{\"sensitive\": \"structured-pii-payload\"}", LocalDateTime.of(2026, 11, 29, 10, 20), null
                        )
                ),
                List.of(),
                null,
                "BATCH-SUM-01"
        );
        dataCenterService.commitBundle(bundle);

        // 调用脱敏摘要接口
        mockMvc.perform(get("/internal/v1/patients/" + p.getPatientPseudoId() + "/summary")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .header(HEADER_ACTOR_ROLE, DOCTOR_ROLE)
                        .header(HEADER_ACTOR_ID, DOCTOR_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientPseudoId").value(p.getPatientPseudoId()))
                .andExpect(jsonPath("$.name").doesNotExist())
                .andExpect(jsonPath("$.phoneMasked").doesNotExist())
                .andExpect(jsonPath("$.birthDate").doesNotExist())
                .andExpect(jsonPath("$.patientNo").doesNotExist())
                .andExpect(jsonPath("$.encounters", hasSize(1)))
                .andExpect(jsonPath("$.encounters[0].attendingDoctor").doesNotExist()) // 严格脱敏
                .andExpect(jsonPath("$.diagnoses", hasSize(1)))
                .andExpect(jsonPath("$.diagnoses[0].icd10Code").value("I10"))
                .andExpect(jsonPath("$.medications", hasSize(1)))
                .andExpect(jsonPath("$.medications[0].drugName").value("络活喜"))
                .andExpect(jsonPath("$.recentReports", hasSize(1)))
                .andExpect(jsonPath("$.clinicalNoteSummaries", hasSize(1)))
                .andExpect(jsonPath("$.clinicalNoteSummaries[0].contentText", org.hamcrest.Matchers.endsWith("...")))
                .andExpect(jsonPath("$.clinicalNoteSummaries[0].structuredJson").doesNotExist())
                .andExpect(jsonPath("$.dataQualityScore").isNumber());
    }
}
