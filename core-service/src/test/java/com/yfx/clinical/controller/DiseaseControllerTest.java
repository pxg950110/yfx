package com.yfx.clinical.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 疾病知识模板与指标定义控制器接口集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DiseaseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    /**
     * 测试查询疾病模板列表返回预置的初始化模板数据。
     *
     * @throws Exception 测试执行异常
     */
    @Test
    @DisplayName("查询疾病模板列表应返回初始化的专病模板")
    void listDiseasesReturnsSeededTemplates() throws Exception {
        mockMvc.perform(get("/api/clinical/v1/diseases"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(2))))
                .andExpect(jsonPath("$[*].code", hasItems("T2DM", "HTN")));
    }

    /**
     * 测试根据疾病编码查询指标定义返回正确疾病和关联指标列表。
     *
     * @throws Exception 测试执行异常
     */
    @Test
    @DisplayName("根据疾病编码查询指标定义应返回关联的指标详情")
    void getDiseaseMetricsReturnsDiseaseAndMetrics() throws Exception {
        mockMvc.perform(get("/api/clinical/v1/diseases/T2DM/metrics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.disease.code", is("T2DM")))
                .andExpect(jsonPath("$.metrics", hasSize(greaterThanOrEqualTo(3))))
                .andExpect(jsonPath("$.metrics[*].code", hasItems("fasting_glucose", "postprandial_glucose", "hba1c")));
    }

    /**
     * 测试查询未知疾病编码返回 404 Not Found。
     *
     * @throws Exception 测试执行异常
     */
    @Test
    @DisplayName("查询不存在的疾病编码应返回 404 状态码")
    void getDiseaseMetricsReturns404ForUnknownDisease() throws Exception {
        mockMvc.perform(get("/api/clinical/v1/diseases/UNKNOWN_DISEASE/metrics"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("未找到该疾病编码: UNKNOWN_DISEASE"));
    }

    /**
     * 测试使用合法载荷成功创建疾病模板。
     *
     * @throws Exception 测试执行异常
     */
    @Test
    @DisplayName("提交合法的疾病模板载荷应创建成功")
    void createDiseaseSucceedsWithValidPayload() throws Exception {
        String payload = """
                {
                    "code": "COPD",
                    "name": "慢性阻塞性肺疾病",
                    "version": "1.0.0",
                    "skillKey": "disease-copd",
                    "screeningRulesJson": "{\\"icd10Prefixes\\":[\\"J44\\"]}",
                    "status": "ACTIVE"
                }
                """;

        mockMvc.perform(post("/api/clinical/v1/diseases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code", is("COPD")))
                .andExpect(jsonPath("$.name", is("慢性阻塞性肺疾病")))
                .andExpect(jsonPath("$.status", is("ACTIVE")));
    }

    /**
     * 测试必填字段缺失时返回 400 Bad Request。
     *
     * @throws Exception 测试执行异常
     */
    @Test
    @DisplayName("必填字段缺失时应返回 400 状态码")
    void createDiseaseReturns400WhenRequiredFieldsMissing() throws Exception {
        String invalidPayload = """
                {
                    "code": "",
                    "name": " ",
                    "skillKey": ""
                }
                """;

        mockMvc.perform(post("/api/clinical/v1/diseases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
    }
}
