package com.yfx.clinical.service;

import com.yfx.clinical.dto.CreateDraftRequest;
import com.yfx.clinical.dto.InterventionDraftResponse;
import com.yfx.clinical.dto.InterventionReviewRequest;
import com.yfx.clinical.entity.InterventionDraft;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 专病临床干预草稿业务逻辑单元/集成测试。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class InterventionServiceTest {

    @Autowired
    private InterventionService interventionService;

    @Autowired
    private PatientEnrollmentService enrollmentService;

    @Test
    @DisplayName("测试干预服务创建、审核与患者视角可见性过滤")
    void testInterventionServiceCoreMethods() {
        var patient = enrollmentService.createPatient("P-SRV-INT-1", "孙七", "M", LocalDate.of(1988, 12, 1), "13500005555", "{}");

        // 1. 创建草稿
        CreateDraftRequest createReq = new CreateDraftRequest(
                patient.getPatientPseudoId(),
                "T2DM",
                "RUN-SRV-1",
                "EXERCISE",
                "{\"plan\":\"每日快走6000步\"}",
                "[]"
        );
        InterventionDraftResponse created = interventionService.createDraft(createReq);
        assertThat(created).isNotNull();
        assertThat(created.status()).isEqualTo(InterventionDraft.STATUS_DRAFT);
        assertThat(created.patientId()).isEqualTo(patient.getId());

        // 2. 根据 ID 查询
        InterventionDraftResponse queried = interventionService.getDraftById(created.id());
        assertThat(queried).isNotNull();
        assertThat(queried.contentJson()).contains("6000步");

        // 3. 患者角色查询列表（合法 actorId） -> 未审核状态不可见
        List<InterventionDraftResponse> patientVisibleBefore = interventionService.listDraftsByPatient(
                patient.getId(), null, "PATIENT", String.valueOf(patient.getId()));
        assertThat(patientVisibleBefore).isEmpty();

        // 3.1 患者角色使用不匹配或缺失的 actorId -> 403 异常
        assertThatThrownBy(() -> interventionService.listDraftsByPatient(
                patient.getId(), null, "PATIENT", "99999"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(rse.getReason()).contains("无权访问其他患者的干预记录");
                });

        assertThatThrownBy(() -> interventionService.listDraftsByPatient(
                patient.getId(), null, "PATIENT", null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                });

        // 4. 医生审核通过
        InterventionReviewRequest reviewReq = new InterventionReviewRequest("DOC-CHIEF-1", "{\"plan\":\"每日快走8000步\"}", true);
        InterventionDraftResponse approved = interventionService.reviewDraft(created.id(), reviewReq);
        assertThat(approved.status()).isEqualTo(InterventionDraft.STATUS_APPROVED);
        assertThat(approved.reviewedBy()).isEqualTo("DOC-CHIEF-1");
        assertThat(approved.contentJson()).contains("8000步");

        // 5. 患者角色再次查询 -> 成功看到已审核方案
        List<InterventionDraftResponse> patientVisibleAfter = interventionService.listDraftsByPatient(
                patient.getId(), null, "PATIENT", String.valueOf(patient.getId()));
        assertThat(patientVisibleAfter).hasSize(1);
        assertThat(patientVisibleAfter.get(0).status()).isEqualTo(InterventionDraft.STATUS_APPROVED);

        // 6. 空值参数防错测试
        assertThat(interventionService.listDraftsByPatient(null, null, null, null)).isEmpty();
        assertThat(interventionService.getDraftById(null)).isNull();

        assertThatThrownBy(() -> interventionService.reviewDraft(null, reviewReq))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> interventionService.reviewDraft(created.id(), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> interventionService.createDraft(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
