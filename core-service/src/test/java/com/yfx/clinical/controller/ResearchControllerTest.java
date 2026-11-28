package com.yfx.clinical.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.dto.CreateResearchProjectRequest;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.entity.ResearchProject;
import com.yfx.clinical.repository.ResearchAuditLogRepository;
import com.yfx.clinical.service.MetricIngestionService;
import com.yfx.clinical.service.PatientEnrollmentService;
import com.yfx.clinical.service.ResearchService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 临床科研管理 REST 控制器集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ResearchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ResearchService researchService;

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Autowired
    private MetricIngestionService ingestionService;

    @Autowired
    private ResearchAuditLogRepository auditRepo;

    @Test
    @DisplayName("测试科研项目全流程 REST 接口：创建、列表查询、受试者筛选、CRF对齐与去标识化矩阵导出")
    void fullResearchWorkflowRestEndpoints() throws Exception {
        // 1. 校验创建项目时缺失 IRB 编号返回 400
        CreateResearchProjectRequest invalidReq = new CreateResearchProjectRequest(
                "无伦理项目", "T2DM", "DOC-PI-1", "   ", "COHORT", "{}"
        );
        mockMvc.perform(post("/api/clinical/v1/research/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidReq)))
                .andExpect(status().isBadRequest());

        // 2. 准备患者基线数据与临床指标
        PatientProfile p1 = enrollmentService.createPatient(
                "P-CTRL-RES-1", "张科研甲", "M", LocalDate.of(1968, 5, 20), "13900001111", "{}"
        );
        enrollmentService.enrollDirect(p1.getId(), "T2DM", "DOC-PI-1", "{}");
        ingestionService.commitEnrichedMetric(
                p1.getId(), "T2DM", null, "CLINICAL_UI", "hba1c", "%", 8.8,
                LocalDateTime.now(), "MANUAL", "DOCTOR", "{}"
        );

        PatientProfile p2 = enrollmentService.createPatient(
                "P-CTRL-RES-2", "李科研乙", "F", LocalDate.of(2010, 5, 20), "13900002222", "{}"
        );
        enrollmentService.enrollDirect(p2.getId(), "T2DM", "DOC-PI-1", "{}");
        ingestionService.commitEnrichedMetric(
                p2.getId(), "T2DM", null, "CLINICAL_UI", "hba1c", "%", 6.0,
                LocalDateTime.now(), "MANUAL", "DOCTOR", "{}"
        );

        // 3. 成功创建科研项目
        CreateResearchProjectRequest validReq = new CreateResearchProjectRequest(
                "T2DM前瞻性队列研究", "T2DM", "DOC-PI-1", "IRB-2026-999", "COHORT",
                "{\"minAge\":40,\"maxAge\":75,\"metricCode\":\"hba1c\",\"minMetricValue\":7.5}"
        );
        String projectRespContent = mockMvc.perform(post("/api/clinical/v1/research/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("T2DM前瞻性队列研究"))
                .andExpect(jsonPath("$.diseaseCode").value("T2DM"))
                .andExpect(jsonPath("$.irbApprovalNo").value("IRB-2026-999"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        ResearchProject project = objectMapper.readValue(projectRespContent, ResearchProject.class);
        Long projectId = project.getId();

        // 4. 查询科研项目列表
        mockMvc.perform(get("/api/clinical/v1/research/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))));

        // 5. 触发队列筛选：仅 p1 符合条件
        mockMvc.perform(post("/api/clinical/v1/research/projects/" + projectId + "/screen")
                        .param("actorId", "DOC-PI-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].subjectCode").value("SUBJ-0001"))
                .andExpect(jsonPath("$[0].inclusionStatus").value("INCLUDED"))
                .andExpect(jsonPath("$[0].patientId").doesNotExist())
                .andExpect(jsonPath("$[0].name").doesNotExist())
                .andExpect(jsonPath("$[0].patientNo").doesNotExist());

        // 6. 自动对齐基线 CRF
        mockMvc.perform(post("/api/clinical/v1/research/projects/" + projectId + "/crf/align-baseline")
                        .param("actorId", "DOC-PI-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].visitCode").value("BASELINE"))
                .andExpect(jsonPath("$[0].qcStatus").value("AUTO_FILLED"));

        // 7. 导出去标识化矩阵并严格校验无 PII 泄露
        mockMvc.perform(get("/api/clinical/v1/research/projects/" + projectId + "/export")
                        .param("actorId", "DOC-PI-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].subjectCode").value("SUBJ-0001"))
                .andExpect(jsonPath("$[0].visitCode").value("BASELINE"))
                .andExpect(jsonPath("$[0].qcStatus").value("AUTO_FILLED"))
                .andExpect(jsonPath("$[0].gender").value("M"))
                .andExpect(jsonPath("$[0].hba1c").value("8.8"))
                .andExpect(jsonPath("$[0].patientId").doesNotExist())
                .andExpect(jsonPath("$[0].patientNo").doesNotExist())
                .andExpect(jsonPath("$[0].name").doesNotExist())
                .andExpect(jsonPath("$[0].phoneMasked").doesNotExist())
                .andExpect(jsonPath("$[0].birthDate").doesNotExist());

        // 8. 验证审计日志已被完整记录（SCREEN、BUILD_CRF、EXPORT 至少3条）
        assertThat(auditRepo.findByProjectId(projectId)).hasSizeGreaterThanOrEqualTo(3);

        // 9. 验证空白 actorId 均被拦截并返回 400 Bad Request
        mockMvc.perform(post("/api/clinical/v1/research/projects/" + projectId + "/screen")
                        .param("actorId", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Actor ID is required for cohort screening audit"));

        mockMvc.perform(post("/api/clinical/v1/research/projects/" + projectId + "/crf/align-baseline")
                        .param("actorId", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Actor ID is required for CRF baseline alignment audit"));

        mockMvc.perform(get("/api/clinical/v1/research/projects/" + projectId + "/export")
                        .param("actorId", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Actor ID is required for de-identified export audit"));
    }
}
