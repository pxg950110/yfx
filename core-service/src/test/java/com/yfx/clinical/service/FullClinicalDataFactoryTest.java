package com.yfx.clinical.service;

import com.yfx.clinical.dto.PatientDossierResponse;
import com.yfx.clinical.dto.SyntheticFactoryRequest;
import com.yfx.clinical.dto.SyntheticFactoryResponse;
import com.yfx.clinical.entity.DataIngestionBatch;
import com.yfx.clinical.repository.DataIngestionBatchRepository;
import com.yfx.clinical.repository.PatientProfileRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 全维临床仿真数据工厂业务测试。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class FullClinicalDataFactoryTest {

    @Autowired
    private FullClinicalDataFactoryService dataFactoryService;

    @Autowired
    private DataCenterService dataCenterService;

    @Autowired
    private PatientProfileRepository profileRepository;

    @Autowired
    private DataIngestionBatchRepository batchRepository;

    @Test
    @DisplayName("generateFullCohort 生成 T2DM/HTN/CKD/COMORBID 队列并达到质量分 >= 95.0")
    void testGenerateFullCohortComplete() {
        SyntheticFactoryRequest request = new SyntheticFactoryRequest(
                4,
                null, // 默认均衡分布 T2DM, HTN, CKD, COMORBID
                90,
                Boolean.TRUE
        );

        SyntheticFactoryResponse response = dataFactoryService.generateFullCohort(request);
        assertThat(response).isNotNull();
        assertThat(response.patientsCreated()).isEqualTo(4);
        assertThat(response.encountersCreated()).isGreaterThanOrEqualTo(8); // 每人 2-4 次
        assertThat(response.diagnosesCreated()).isGreaterThanOrEqualTo(4);
        assertThat(response.medicationsCreated()).isGreaterThanOrEqualTo(4);
        assertThat(response.reportsCreated()).isGreaterThanOrEqualTo(4);
        assertThat(response.documentsCreated()).isGreaterThanOrEqualTo(4);
        assertThat(response.metricsCreated()).isGreaterThanOrEqualTo(20);
        assertThat(response.averageQualityScore()).isGreaterThanOrEqualTo(95.0);

        // 验证接入批次台账记录
        Optional<DataIngestionBatch> batchOpt = batchRepository.findByBatchNo(response.batchNo());
        assertThat(batchOpt).isPresent();
        DataIngestionBatch batch = batchOpt.get();
        assertThat(batch.getSourceFormat()).isEqualTo("SYNTHETIC");
        assertThat(batch.getStatus()).isEqualTo(DataIngestionBatch.STATUS_COMPLETED);
        assertThat(batch.getQualityScore()).isGreaterThanOrEqualTo(95.0);

        // 验证每个生成的患者全维档案完整性
        List<Long> patientIds = profileRepository.findAll()
                .stream()
                .map(p -> p.getId())
                .toList();
        assertThat(patientIds).hasSizeGreaterThanOrEqualTo(4);

        for (Long pid : patientIds.subList(patientIds.size() - 4, patientIds.size())) {
            PatientDossierResponse dossier = dataCenterService.getPatientDossier(pid);
            assertThat(dossier.quality().score()).isGreaterThanOrEqualTo(95);
            assertThat(dossier.encounters()).isNotEmpty();
            assertThat(dossier.diagnoses()).isNotEmpty();
            assertThat(dossier.medications()).isNotEmpty();
            assertThat(dossier.labExamReports()).isNotEmpty();
            assertThat(dossier.clinicalDocuments()).isNotEmpty();
            assertThat(dossier.metrics()).isNotEmpty();
        }
    }

    @Test
    @DisplayName("generateFullCohort 支持关闭生成病历文书")
    void testGenerateWithoutUnstructuredNotes() {
        SyntheticFactoryRequest request = new SyntheticFactoryRequest(
                2,
                null,
                30,
                Boolean.FALSE
        );

        SyntheticFactoryResponse response = dataFactoryService.generateFullCohort(request);
        assertThat(response.patientsCreated()).isEqualTo(2);
        assertThat(response.documentsCreated()).isEqualTo(0);
        assertThat(response.encountersCreated()).isGreaterThanOrEqualTo(4);
        assertThat(response.metricsCreated()).isGreaterThan(0);
    }

    @Test
    @DisplayName("入参范围异常校验：患者数 1..200，天数 1..365")
    void testRequestValidation() {
        // patientCount <= 0
        assertThrows(IllegalArgumentException.class, () ->
                dataFactoryService.generateFullCohort(new SyntheticFactoryRequest(0, null, 90, true)));

        // patientCount > 200
        assertThrows(IllegalArgumentException.class, () ->
                dataFactoryService.generateFullCohort(new SyntheticFactoryRequest(201, null, 90, true)));

        // days <= 0
        assertThrows(IllegalArgumentException.class, () ->
                dataFactoryService.generateFullCohort(new SyntheticFactoryRequest(10, null, 0, true)));

        // days > 365
        assertThrows(IllegalArgumentException.class, () ->
                dataFactoryService.generateFullCohort(new SyntheticFactoryRequest(10, null, 366, true)));
    }
}
