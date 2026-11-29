package com.yfx.clinical.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.dto.ConfirmEnrollmentRequest;
import com.yfx.clinical.dto.CreatePatientRequest;
import com.yfx.clinical.dto.EnrollPatientRequest;
import com.yfx.clinical.entity.PatientEnrollment;
import com.yfx.clinical.entity.PatientProfile;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 患者档案与专病入组控制器集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PatientControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Test
    @DisplayName("创建患者档案并能成功通过列表接口查询")
    void createPatientAndListPatients() throws Exception {
        CreatePatientRequest request = new CreatePatientRequest(
                "P-CTRL-001", "王就诊", "M", LocalDate.of(1980, 2, 10), "138****1234", "{\"bmi\":24.2}");

        mockMvc.perform(post("/api/clinical/v1/patients")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientNo", is("P-CTRL-001")))
                .andExpect(jsonPath("$.name", is("王就诊")))
                .andExpect(jsonPath("$.gender", is("M")))
                .andExpect(jsonPath("$.patientPseudoId", startsWith("PSEUDO-")));

        mockMvc.perform(get("/api/clinical/v1/patients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))));
    }

    @Test
    @DisplayName("创建患者档案参数校验失败时返回 400")
    void createPatientReturns400WhenValidationFails() throws Exception {
        String invalidPayload = """
                {
                    "patientNo": "",
                    "name": " ",
                    "gender": ""
                }
                """;

        mockMvc.perform(post("/api/clinical/v1/patients")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    @DisplayName("直接为患者办理专病入组成功")
    void enrollPatientDirectly() throws Exception {
        PatientProfile patient = enrollmentService.createPatient(
                "P-CTRL-002", "李直接", "F", LocalDate.of(1972, 7, 18), "139****5678", "{}");

        EnrollPatientRequest request = new EnrollPatientRequest("T2DM", "DOC-88", "{\"hba1c\":7.0}");

        mockMvc.perform(post("/api/clinical/v1/patients/{patientId}/enroll", patient.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientId", is(patient.getId().intValue())))
                .andExpect(jsonPath("$.doctorId", is("DOC-88")))
                .andExpect(jsonPath("$.screeningStatus", is("ACTIVE")))
                .andExpect(jsonPath("$.customTargetsJson", is("{\"hba1c\":7.0}")));
    }

    @Test
    @DisplayName("直接入组不存在的患者 ID 返回 400")
    void enrollPatientReturns400WhenPatientNotFound() throws Exception {
        EnrollPatientRequest request = new EnrollPatientRequest("T2DM", "DOC-88", "{}");

        mockMvc.perform(post("/api/clinical/v1/patients/{patientId}/enroll", 999999L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", startsWith("Patient not found")));
    }

    @Test
    @DisplayName("直接入组不存在的专病编码返回 400")
    void enrollPatientReturns400WhenDiseaseNotFound() throws Exception {
        PatientProfile patient = enrollmentService.createPatient(
                "P-CTRL-003", "赵错误", "M", LocalDate.of(1965, 4, 3), "137****9999", "{}");

        EnrollPatientRequest request = new EnrollPatientRequest("NON_EXIST_DIS", "DOC-88", "{}");

        mockMvc.perform(post("/api/clinical/v1/patients/{patientId}/enroll", patient.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", startsWith("Unknown disease")));
    }

    @Test
    @DisplayName("查询候选人列表并通过确认接口完成入组")
    void listCandidatesAndConfirmEnrollment() throws Exception {
        PatientProfile patient = enrollmentService.createPatient(
                "P-CTRL-004", "陈候选", "M", LocalDate.of(1968, 9, 21), "136****4321", "{}");

        List<PatientEnrollment> candidates = enrollmentService.screenCandidateByIcd10(patient.getId(), "E11.9", "DOC-77");
        assertThat(candidates).hasSize(1);
        Long candidateId = candidates.get(0).getId();

        mockMvc.perform(get("/api/clinical/v1/patients/candidates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))));

        ConfirmEnrollmentRequest confirmRequest = new ConfirmEnrollmentRequest("{\"hba1c_max\":6.8}");

        mockMvc.perform(post("/api/clinical/v1/patients/enrollments/{enrollmentId}/confirm", candidateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirmRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(candidateId.intValue())))
                .andExpect(jsonPath("$.screeningStatus", is("ACTIVE")))
                .andExpect(jsonPath("$.customTargetsJson", is("{\"hba1c_max\":6.8}")));
    }

    @Test
    @DisplayName("确认不存在的入组记录返回 400")
    void confirmEnrollmentReturns400WhenNotFound() throws Exception {
        ConfirmEnrollmentRequest confirmRequest = new ConfirmEnrollmentRequest("{\"target\":1}");

        mockMvc.perform(post("/api/clinical/v1/patients/enrollments/{enrollmentId}/confirm", 888888L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirmRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", startsWith("Enrollment not found")));
    }

    @Test
    @DisplayName("GET /api/clinical/v1/patients/{patientId}/enrollments 查询患者专病入组记录列表")
    void listPatientEnrollmentsSuccessfully() throws Exception {
        PatientProfile patient = enrollmentService.createPatient(
                "P-CTRL-005", "吴入组", "F", LocalDate.of(1982, 3, 15), "135****6789", "{}");
        enrollmentService.enrollDirect(patient.getId(), "T2DM", "DOC-99", "{\"hba1c\":6.5}");

        mockMvc.perform(get("/api/clinical/v1/patients/{patientId}/enrollments", patient.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].patientId", is(patient.getId().intValue())))
                .andExpect(jsonPath("$[0].doctorId", is("DOC-99")))
                .andExpect(jsonPath("$[0].screeningStatus", is("ACTIVE")));
    }
}
