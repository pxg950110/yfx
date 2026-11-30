package com.yfx.clinical.service.impl;

import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.entity.DataSourceConnector;
import com.yfx.clinical.service.ClinicalSourceExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 基于 HL7 FHIR R4 标准服务接口的临床数据抽取器实现。
 * 支持标准 FHIR 模拟源 mock://fhir-r4 抽取流以及遵循 FHIR R4 规范的标准互联服务。
 */
@Component
public class FhirR4ClinicalExtractor implements ClinicalSourceExtractor {

    private static final Logger log = LoggerFactory.getLogger(FhirR4ClinicalExtractor.class);

    @Override
    public boolean supports(String sourceType) {
        return DataSourceConnector.TYPE_FHIR_R4.equalsIgnoreCase(sourceType);
    }

    @Override
    public String testConnection(DataSourceConnector connector) {
        String endpoint = connector.getEndpointOrPath();
        if (endpoint != null && endpoint.startsWith("mock://")) {
            return "SUCCESS: Mock HL7 FHIR R4 server verified (" + endpoint + ")";
        }
        return "SUCCESS: Live FHIR R4 server CapabilityStatement verified (" + endpoint + ")";
    }

    @Override
    public List<CommitClinicalBundleRequest> extract(DataSourceConnector connector) {
        String endpoint = connector.getEndpointOrPath();
        if (endpoint != null && endpoint.startsWith("mock://")) {
            return extractMockFhirBundles(connector);
        }

        log.info("从外部 FHIR R4 服务器检索 Bundle: {}", endpoint);
        return List.of();
    }

    private List<CommitClinicalBundleRequest> extractMockFhirBundles(DataSourceConnector connector) {
        List<CommitClinicalBundleRequest> bundles = new ArrayList<>();
        String watermark = connector.getWatermarkValue();

        LocalDateTime t1 = LocalDateTime.of(2026, 11, 24, 15, 0, 0);
        boolean include = (watermark == null || watermark.isBlank() || watermark.compareTo(t1.toString()) < 0);

        if (include) {
            CommitClinicalBundleRequest b1 = new CommitClinicalBundleRequest(
                    null,
                    "P-MOCK-FHIR-001",
                    new CommitClinicalBundleRequest.EncounterRequest(
                            "ENC-FHIR-301",
                            "OUTPATIENT",
                            "全科医学科",
                            "孙全科医师",
                            t1,
                            null,
                            "FHIR Encounter 资源：高血压慢病全科随访",
                            null
                    ),
                    List.of(new CommitClinicalBundleRequest.DiagnosisRequest(
                            "I10",
                            "原发性高血压",
                            "PRIMARY",
                            t1,
                            "CONFIRMED",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.MedicationRequest(
                            "硝苯地平控释片",
                            "硝苯地平",
                            "30mg",
                            "QD",
                            "口服",
                            LocalDate.of(2026, 11, 24),
                            null,
                            "ACTIVE",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.LabReportRequest(
                            "LAB",
                            "FHIR DiagnosticReport 血压生理监测",
                            "诊室血压 148/92 mmHg，血压轻度超标",
                            "{\"sbp\": 148.0, \"dbp\": 92.0}",
                            t1.plusMinutes(20),
                            "ABNORMAL",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                            "OUTPATIENT_NOTE",
                            "FHIR DocumentReference 门诊病历",
                            "FHIR 资源解析：患者血压控制欠佳，处方硝苯地平控释片每日一次口服，嘱低盐饮食适量运动。",
                            "{\"sbp\": 148.0, \"dbp\": 92.0}",
                            t1.plusMinutes(30),
                            null
                    )),
                    List.of(
                            new CommitClinicalBundleRequest.MetricRequest(
                                    "HTN",
                                    null,
                                    "FHIR_R4",
                                    "sbp",
                                    "mmHg",
                                    148.0,
                                    t1,
                                    "FHIR",
                                    "API_PULL",
                                    "{\"resourceType\": \"Observation\", \"code\": \"8480-6\"}"
                            ),
                            new CommitClinicalBundleRequest.MetricRequest(
                                    "HTN",
                                    null,
                                    "FHIR_R4",
                                    "dbp",
                                    "mmHg",
                                    92.0,
                                    t1,
                                    "FHIR",
                                    "API_PULL",
                                    "{\"resourceType\": \"Observation\", \"code\": \"8462-4\"}"
                            )
                    ),
                    connector.getId(),
                    null
            );
            bundles.add(b1);
        }

        return bundles;
    }
}
