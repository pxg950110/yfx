package com.yfx.clinical.service;

import com.yfx.clinical.entity.PatientEnrollment;
import com.yfx.clinical.entity.PatientProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 患者档案与专病入组服务集成测试。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PatientEnrollmentServiceTest {

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Test
    @DisplayName("ICD-10命中筛查规则生成候选入组记录并支持专病确诊入组与自定义目标设定")
    void screensIcd10AsCandidateAndConfirmsWithCustomTargets() {
        PatientProfile patient = enrollmentService.createPatient(
                "P-2026-001", "张测试", "M", LocalDate.of(1960, 5, 12), "138****0001", "{}");
        assertThat(patient.getPatientPseudoId()).startsWith("PSEUDO-");

        List<PatientEnrollment> candidates = enrollmentService.screenCandidateByIcd10(patient.getId(), "E11.9", "DOC-1");
        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).getScreeningStatus()).isEqualTo("CANDIDATE");

        PatientEnrollment active = enrollmentService.confirmEnrollment(candidates.get(0).getId(), "{\"hba1c_max\":7.5}");
        assertThat(active.getScreeningStatus()).isEqualTo("ACTIVE");
        assertThat(active.getCustomTargetsJson()).contains("7.5");
    }

    @Test
    @DisplayName("已存在患者编号时创建患者返回已有档案记录")
    void createPatientReturnsExistingWhenPatientNoAlreadyExists() {
        PatientProfile patient1 = enrollmentService.createPatient(
                "P-2026-002", "李测试", "F", LocalDate.of(1975, 8, 20), "139****0002", "{\"allergies\":[]}");
        PatientProfile patient2 = enrollmentService.createPatient(
                "P-2026-002", "李测试重名", "F", LocalDate.of(1975, 8, 20), "139****0002", "{}");

        assertThat(patient2.getId()).isEqualTo(patient1.getId());
        assertThat(patient2.getPatientPseudoId()).isEqualTo(patient1.getPatientPseudoId());
        assertThat(patient2.getName()).isEqualTo("李测试");
    }

    @Test
    @DisplayName("重复筛查相同ICD-10不会重复生成候选入组记录")
    void screenCandidateByIcd10DoesNotDuplicateEnrollment() {
        PatientProfile patient = enrollmentService.createPatient(
                "P-2026-003", "王测试", "M", LocalDate.of(1982, 3, 15), "137****0003", "{}");

        List<PatientEnrollment> firstScreen = enrollmentService.screenCandidateByIcd10(patient.getId(), "E11.9", "DOC-1");
        assertThat(firstScreen).hasSize(1);

        List<PatientEnrollment> secondScreen = enrollmentService.screenCandidateByIcd10(patient.getId(), "E11.9", "DOC-1");
        assertThat(secondScreen).isEmpty();
    }

    @Test
    @DisplayName("未匹配任何专病筛查前缀时返回空列表")
    void screenCandidateByIcd10ReturnsEmptyWhenNoPrefixMatches() {
        PatientProfile patient = enrollmentService.createPatient(
                "P-2026-004", "赵测试", "M", LocalDate.of(1990, 1, 1), "136****0004", "{}");

        List<PatientEnrollment> candidates = enrollmentService.screenCandidateByIcd10(patient.getId(), "Z00.0", "DOC-1");
        assertThat(candidates).isEmpty();
    }

    @Test
    @DisplayName("直接入组专病成功且状态为ACTIVE")
    void enrollDirectSuccessfullyEnrollsPatient() {
        PatientProfile patient = enrollmentService.createPatient(
                "P-2026-005", "钱测试", "F", LocalDate.of(1985, 11, 5), "135****0005", "{}");

        PatientEnrollment enrollment = enrollmentService.enrollDirect(
                patient.getId(), "T2DM", "DOC-2", "{\"target_fbg\":6.0}");

        assertThat(enrollment.getId()).isNotNull();
        assertThat(enrollment.getScreeningStatus()).isEqualTo("ACTIVE");
        assertThat(enrollment.getDoctorId()).isEqualTo("DOC-2");
        assertThat(enrollment.getCustomTargetsJson()).contains("6.0");
    }

    @Test
    @DisplayName("直接入组不存在的疾病编码抛出非法参数异常")
    void enrollDirectThrowsExceptionWhenDiseaseNotFound() {
        PatientProfile patient = enrollmentService.createPatient(
                "P-2026-006", "孙测试", "M", LocalDate.of(1978, 6, 25), "134****0006", "{}");

        assertThatThrownBy(() -> enrollmentService.enrollDirect(patient.getId(), "UNKNOWN_DIS", "DOC-3", "{}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown disease");
    }

    @Test
    @DisplayName("确认不存在的入组记录抛出非法参数异常")
    void confirmEnrollmentThrowsExceptionWhenNotFound() {
        assertThatThrownBy(() -> enrollmentService.confirmEnrollment(999999L, "{}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Enrollment not found");
    }
}
