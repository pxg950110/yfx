package com.yfx.clinical.controller;

import com.yfx.clinical.dto.CreateDraftRequest;
import com.yfx.clinical.dto.InterventionDraftResponse;
import com.yfx.clinical.entity.InterventionDraft;
import com.yfx.clinical.service.InterventionService;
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

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 专病临床干预草稿审核与查询接口集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class InterventionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Autowired
    private InterventionService interventionService;

    @Test
    @DisplayName("测试医生审核干预草稿通过与驳回流程")
    void testReviewDraftWorkflow() throws Exception {
        var patient = enrollmentService.createPatient("P-INTERV-1", "王五", "M", LocalDate.of(1985, 3, 15), "13700003333", "{}");

        // 创建一条草稿
        InterventionDraftResponse draft = interventionService.createDraft(new CreateDraftRequest(
                patient.getPatientPseudoId(),
                "T2DM",
                "RUN-001",
                "FOLLOWUP",
                "{\"plan\":\"基础随访建议\"}",
                "[]"
        ));

        // 1. 审核参数校验失败（缺少审核结果） -> 400
        mockMvc.perform(post("/api/clinical/v1/interventions/" + draft.id() + "/review")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"doctorId\":\"DOC-001\"}"))
                .andExpect(status().isBadRequest());

        // 2. 医生审核通过并修改正文 -> 200 APPROVED
        mockMvc.perform(post("/api/clinical/v1/interventions/" + draft.id() + "/review")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"doctorId\":\"DOC-001\",\"contentJson\":\"{\\\"plan\\\":\\\"修改后的随访建议\\\"}\",\"approved\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(draft.id()))
                .andExpect(jsonPath("$.status").value(InterventionDraft.STATUS_APPROVED))
                .andExpect(jsonPath("$.reviewedBy").value("DOC-001"))
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty())
                .andExpect(jsonPath("$.contentJson").value("{\"plan\":\"修改后的随访建议\"}"));

        // 3. 再次驳回 -> 200 REJECTED
        mockMvc.perform(post("/api/clinical/v1/interventions/" + draft.id() + "/review")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"doctorId\":\"DOC-002\",\"approved\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(InterventionDraft.STATUS_REJECTED))
                .andExpect(jsonPath("$.reviewedBy").value("DOC-002"));

        // 4. 审核不存在的草稿 -> 400 Bad Request
        mockMvc.perform(post("/api/clinical/v1/interventions/999999/review")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"doctorId\":\"DOC-001\",\"approved\":true}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("测试患者角色与医生角色查询干预列表的可见性隔离")
    void testPatientRoleDraftVisibilityIsolation() throws Exception {
        var patient = enrollmentService.createPatient("P-INTERV-2", "赵六", "F", LocalDate.of(1992, 8, 20), "13600004444", "{}");

        // 创建两条草稿：草稿 1 保持 DRAFT，草稿 2 审核为 APPROVED
        InterventionDraftResponse draft1 = interventionService.createDraft(new CreateDraftRequest(
                patient.getPatientPseudoId(),
                "T2DM",
                "RUN-002",
                "FOLLOWUP",
                "{\"plan\":\"草稿1\"}",
                "[]"
        ));

        InterventionDraftResponse draft2 = interventionService.createDraft(new CreateDraftRequest(
                patient.getPatientPseudoId(),
                "T2DM",
                "RUN-003",
                "DIET",
                "{\"plan\":\"草稿2\"}",
                "[]"
        ));

        // 审核通过草稿 2
        mockMvc.perform(post("/api/clinical/v1/interventions/" + draft2.id() + "/review")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"doctorId\":\"DOC-CHIEF\",\"approved\":true}"))
                .andExpect(status().isOk());

        // 1. 医生角色查询全部 -> 看到 2 条（1 条 DRAFT，1 条 APPROVED）
        mockMvc.perform(get("/api/clinical/v1/interventions/patient/" + patient.getId())
                        .header("X-Actor-Role", "DOCTOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        // 2. 医生角色按状态查询 DRAFT -> 看到 1 条
        mockMvc.perform(get("/api/clinical/v1/interventions/patient/" + patient.getId())
                        .param("status", "DRAFT")
                        .header("X-Actor-Role", "DOCTOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(draft1.id()));

        // 3. 患者角色缺少 X-Actor-Id -> 403 Forbidden
        mockMvc.perform(get("/api/clinical/v1/interventions/patient/" + patient.getId())
                        .header("X-Actor-Role", "PATIENT"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("无权访问其他患者的干预记录"));

        // 3.1 患者角色使用不匹配的 X-Actor-Id 尝试越权访问 -> 403 Forbidden
        mockMvc.perform(get("/api/clinical/v1/interventions/patient/" + patient.getId())
                        .header("X-Actor-Role", "PATIENT")
                        .header("X-Actor-Id", "999999"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("无权访问其他患者的干预记录"));

        // 3.2 患者角色使用匹配的 X-Actor-Id 查询（不带状态过滤） -> 仅看到已通过的草稿 2，绝不能看到草稿 1
        mockMvc.perform(get("/api/clinical/v1/interventions/patient/" + patient.getId())
                        .header("X-Actor-Role", "PATIENT")
                        .header("X-Actor-Id", String.valueOf(patient.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(draft2.id()))
                .andExpect(jsonPath("$[0].status").value("APPROVED"));

        // 4. 患者角色尝试主动查询 DRAFT 状态 -> 返回空列表，隔离未审核草稿
        mockMvc.perform(get("/api/clinical/v1/interventions/patient/" + patient.getId())
                        .param("status", "DRAFT")
                        .header("X-Actor-Role", "PATIENT")
                        .header("X-Actor-Id", String.valueOf(patient.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }
}
