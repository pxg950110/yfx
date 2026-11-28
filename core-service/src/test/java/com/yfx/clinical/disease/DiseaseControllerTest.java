package com.yfx.clinical.disease;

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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DiseaseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void listDiseasesReturnsSeededTemplates() throws Exception {
        mockMvc.perform(get("/api/clinical/v1/diseases"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(2))))
                .andExpect(jsonPath("$[*].code", hasItems("T2DM", "HTN")));
    }

    @Test
    void getDiseaseMetricsReturnsDiseaseAndMetrics() throws Exception {
        mockMvc.perform(get("/api/clinical/v1/diseases/T2DM/metrics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.disease.code", is("T2DM")))
                .andExpect(jsonPath("$.metrics", hasSize(greaterThanOrEqualTo(3))))
                .andExpect(jsonPath("$.metrics[*].code", hasItems("fasting_glucose", "postprandial_glucose", "hba1c")));
    }

    @Test
    void getDiseaseMetricsReturns404ForUnknownDisease() throws Exception {
        mockMvc.perform(get("/api/clinical/v1/diseases/UNKNOWN_DISEASE/metrics"))
                .andExpect(status().isNotFound());
    }

    @Test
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

    @Test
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
                .andExpect(status().isBadRequest());
    }
}
