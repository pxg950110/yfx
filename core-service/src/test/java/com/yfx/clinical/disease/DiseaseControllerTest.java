package com.yfx.clinical.disease;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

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
}
