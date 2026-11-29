package com.yfx.clinical.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.dto.DirectMetricRequest;
import com.yfx.clinical.dto.RawEventRequest;
import com.yfx.clinical.dto.ReviewDecisionRequest;
import com.yfx.clinical.entity.EnrichmentReviewItem;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.entity.RawClinicalEvent;
import com.yfx.clinical.service.MetricIngestionService;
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

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 原始事件摄取、结构化审核与指标预警控制器集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class IngestionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Autowired
    private MetricIngestionService ingestionService;

    @Test
    @DisplayName("POST /ingestion/events 成功接收原始临床事件")
    void ingestRawEventSuccessfully() throws Exception {
        RawEventRequest req = new RawEventRequest(
                "HIS_LIS", "EVT-CTRL-101", "P-CTRL-901", "LAB", "{\"test\":\"ok\"}", "检验原始报告");

        mockMvc.perform(post("/api/clinical/v1/ingestion/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceSystem", is("HIS_LIS")))
                .andExpect(jsonPath("$.externalEventId", is("EVT-CTRL-101")))
                .andExpect(jsonPath("$.patientRef", is("P-CTRL-901")))
                .andExpect(jsonPath("$.eventType", is("LAB")))
                .andExpect(jsonPath("$.processStatus", is("RECEIVED")));
    }

    @Test
    @DisplayName("POST /ingestion/events 参数校验失败时返回 400")
    void ingestRawEventValidationFailsReturns400() throws Exception {
        String invalidPayload = """
                {
                    "sourceSystem": "",
                    "externalEventId": " ",
                    "patientRef": "",
                    "eventType": ""
                }
                """;

        mockMvc.perform(post("/api/clinical/v1/ingestion/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /metrics/direct 直接录入专病指标成功并返回 DTO")
    void recordDirectMetricSuccessfully() throws Exception {
        PatientProfile patient = enrollmentService.createPatient(
                "P-CTRL-902", "李直接", "F", LocalDate.of(1985, 5, 20), "139****9002", "{}");
        enrollmentService.enrollDirect(patient.getId(), "T2DM", "DOC-1", "{}");

        DirectMetricRequest req = new DirectMetricRequest(
                patient.getId(), "T2DM", "fasting_glucose", 6.2, "mmol/L", LocalDateTime.now());

        mockMvc.perform(post("/api/clinical/v1/metrics/direct")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientId", is(patient.getId().intValue())))
                .andExpect(jsonPath("$.metricCode", is("fasting_glucose")))
                .andExpect(jsonPath("$.valueNum", is(6.2)))
                .andExpect(jsonPath("$.unit", is("mmol/L")))
                .andExpect(jsonPath("$.source", is("MANUAL")));
    }

    @Test
    @DisplayName("POST /metrics/direct 校验失败返回 400")
    void recordDirectMetricValidationFailsReturns400() throws Exception {
        String invalidPayload = """
                {
                    "patientId": null,
                    "diseaseCode": "",
                    "metricCode": "",
                    "value": null,
                    "unit": ""
                }
                """;

        mockMvc.perform(post("/api/clinical/v1/metrics/direct")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /enrichment/reviews 查询待审核队列列表")
    void listPendingReviewsSuccessfully() throws Exception {
        PatientProfile patient = enrollmentService.createPatient(
                "P-CTRL-903", "赵审核", "M", LocalDate.of(1978, 1, 15), "138****9003", "{}");
        RawClinicalEvent raw = ingestionService.recordRawEvent(
                "EMR", "EVT-CTRL-301", patient.getPatientNo(), "EMR", "{}", "就诊记录待审核");
        ingestionService.flagForReview(
                raw.getId(), patient.getId(), "T2DM", "{\"val\":8.5}", "[]", 0.55, "摘录");

        mockMvc.perform(get("/api/clinical/v1/enrichment/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$[0].reviewStatus", is("PENDING")));
    }

    @Test
    @DisplayName("POST /enrichment/reviews/{id}/approve 审核通过并生成指标记录")
    void approveReviewItemSuccessfully() throws Exception {
        PatientProfile patient = enrollmentService.createPatient(
                "P-CTRL-904", "钱审核", "F", LocalDate.of(1966, 6, 6), "137****9004", "{}");
        RawClinicalEvent raw = ingestionService.recordRawEvent(
                "EMR", "EVT-CTRL-401", patient.getPatientNo(), "EMR", "{}", "患者血压记录");
        EnrichmentReviewItem review = ingestionService.flagForReview(
                raw.getId(), patient.getId(), "HTN", "{\"sbp\":150}", "[]", 0.6, "摘要");

        ReviewDecisionRequest req = new ReviewDecisionRequest("DOC-SPECIALIST", 150.0, "sbp", "mmHg");

        mockMvc.perform(post("/api/clinical/v1/enrichment/reviews/{id}/approve", review.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(review.getId().intValue())))
                .andExpect(jsonPath("$.reviewStatus", is("ACCEPTED")))
                .andExpect(jsonPath("$.reviewedBy", is("DOC-SPECIALIST")));
    }

    @Test
    @DisplayName("GET /alerts/pending 查询待处理预警事件列表")
    void listPendingAlertsSuccessfully() throws Exception {
        PatientProfile patient = enrollmentService.createPatient(
                "P-CTRL-905", "孙预警", "M", LocalDate.of(1955, 12, 1), "136****9005", "{}");
        enrollmentService.enrollDirect(patient.getId(), "T2DM", "DOC-1", "{}");

        // 录入超高危血糖 (> 16.7 mmol/L) 触发 CRITICAL 预警
        ingestionService.commitEnrichedMetric(
                patient.getId(), "T2DM", null, "CLINICAL_UI", "fasting_glucose", "mmol/L",
                18.5, LocalDateTime.now(), "MANUAL", "DOCTOR", "{}");

        mockMvc.perform(get("/api/clinical/v1/alerts/pending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$[0].severity", is("CRITICAL")))
                .andExpect(jsonPath("$[0].status", is("PENDING")));
    }

    @Test
    @DisplayName("GET /api/clinical/v1/metrics/patient/{patientId} 查询患者指标记录列表")
    void listPatientMetricsSuccessfully() throws Exception {
        PatientProfile patient = enrollmentService.createPatient(
                "P-CTRL-906", "周指标", "M", LocalDate.of(1975, 8, 8), "139****9006", "{}");
        enrollmentService.enrollDirect(patient.getId(), "T2DM", "DOC-1", "{}");

        ingestionService.commitEnrichedMetric(
                patient.getId(), "T2DM", null, "CLINICAL_UI", "fasting_glucose", "mmol/L",
                6.5, LocalDateTime.now(), "MANUAL", "DOCTOR", "{}");

        mockMvc.perform(get("/api/clinical/v1/metrics/patient/{patientId}", patient.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].patientId", is(patient.getId().intValue())))
                .andExpect(jsonPath("$[0].metricCode", is("fasting_glucose")))
                .andExpect(jsonPath("$[0].valueNum", is(6.5)));
    }
}
