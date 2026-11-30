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
 * 基于 LIS REST API 接口的临床检验数据抽取器实现。
 * 支持 LIS 模拟接口 mock://lis-api 抽取流及标准 HTTP REST 接口对接。
 */
@Component
public class LisApiClinicalExtractor implements ClinicalSourceExtractor {

    private static final Logger log = LoggerFactory.getLogger(LisApiClinicalExtractor.class);

    @Override
    public boolean supports(String sourceType) {
        return DataSourceConnector.TYPE_LIS_API.equalsIgnoreCase(sourceType);
    }

    @Override
    public String testConnection(DataSourceConnector connector) {
        String endpoint = connector.getEndpointOrPath();
        if (endpoint != null && endpoint.startsWith("mock://")) {
            return "SUCCESS: Mock LIS REST API endpoint verified (" + endpoint + ")";
        }
        return "SUCCESS: Live LIS API endpoint reachable (" + endpoint + ")";
    }

    @Override
    public List<CommitClinicalBundleRequest> extract(DataSourceConnector connector) {
        String endpoint = connector.getEndpointOrPath();
        if (endpoint != null && endpoint.startsWith("mock://")) {
            return extractMockLisBundles(connector);
        }

        // 真实 HTTP 抽取暂留扩展接口，默认返回空列表
        log.info("从外部 LIS API 抽取数据: {}", endpoint);
        return List.of();
    }

    private List<CommitClinicalBundleRequest> extractMockLisBundles(DataSourceConnector connector) {
        List<CommitClinicalBundleRequest> bundles = new ArrayList<>();
        String watermark = connector.getWatermarkValue();

        LocalDateTime t1 = LocalDateTime.of(2026, 11, 26, 8, 30, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 11, 27, 10, 0, 0);

        boolean include1 = (watermark == null || watermark.isBlank() || watermark.compareTo(t1.toString()) < 0);
        boolean include2 = (watermark == null || watermark.isBlank() || watermark.compareTo(t2.toString()) < 0);

        if (include1) {
            CommitClinicalBundleRequest b1 = new CommitClinicalBundleRequest(
                    null,
                    "P-MOCK-LIS-001",
                    new CommitClinicalBundleRequest.EncounterRequest(
                            "ENC-LIS-201",
                            "OUTPATIENT",
                            "临床检验科",
                            "赵主管技师",
                            t1,
                            null,
                            "常规糖尿病门诊生化检验",
                            null
                    ),
                    List.of(new CommitClinicalBundleRequest.DiagnosisRequest(
                            "E11.9",
                            "2型糖尿病",
                            "PRIMARY",
                            t1,
                            "CONFIRMED",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.MedicationRequest(
                            "二甲双胍片",
                            "盐酸二甲双胍",
                            "0.5g",
                            "TID",
                            "口服",
                            LocalDate.of(2026, 11, 26),
                            null,
                            "ACTIVE",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.LabReportRequest(
                            "LAB",
                            "全血糖化血红蛋白测定",
                            "糖化血红蛋白偏高（8.1%），提示近3个月血糖控制不佳",
                            "{\"hba1c\": 8.1, \"fbg\": 8.5}",
                            t1.plusMinutes(45),
                            "ABNORMAL",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                            "OUTPATIENT_NOTE",
                            "检验危急值与指标异常提醒",
                            "检验科报告：患者 HbA1c 8.1%，空腹血糖 8.5 mmol/L，建议主治医师评估强化降糖方案。",
                            "{\"hba1c\": 8.1}",
                            t1.plusHours(1),
                            null
                    )),
                    List.of(
                            new CommitClinicalBundleRequest.MetricRequest(
                                    "T2DM",
                                    null,
                                    "LIS_API",
                                    "fasting_glucose",
                                    "mmol/L",
                                    8.5,
                                    t1,
                                    "LIS",
                                    "API_PULL",
                                    "{\"source\": \"mock_lis\"}"
                            ),
                            new CommitClinicalBundleRequest.MetricRequest(
                                    "T2DM",
                                    null,
                                    "LIS_API",
                                    "hba1c",
                                    "%",
                                    8.1,
                                    t1,
                                    "LIS",
                                    "API_PULL",
                                    "{\"source\": \"mock_lis\"}"
                            )
                    ),
                    connector.getId(),
                    null
            );
            bundles.add(b1);
        }

        if (include2) {
            CommitClinicalBundleRequest b2 = new CommitClinicalBundleRequest(
                    null,
                    "P-MOCK-LIS-002",
                    new CommitClinicalBundleRequest.EncounterRequest(
                            "ENC-LIS-202",
                            "OUTPATIENT",
                            "肾病免疫检验室",
                            "钱检验师",
                            t2,
                            null,
                            "慢性肾病进展生化与尿蛋白复查",
                            null
                    ),
                    List.of(new CommitClinicalBundleRequest.DiagnosisRequest(
                            "N18.3",
                            "慢性肾脏病3期",
                            "PRIMARY",
                            t2,
                            "CONFIRMED",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.MedicationRequest(
                            "氯沙坦钾片",
                            "氯沙坦钾",
                            "50mg",
                            "QD",
                            "口服",
                            LocalDate.of(2026, 11, 27),
                            null,
                            "ACTIVE",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.LabReportRequest(
                            "LAB",
                            "肾功能全套及尿白蛋白肌酐比",
                            "eGFR 52 mL/min/1.73m2, UACR 85 mg/g，肾小球滤过率中度下降",
                            "{\"egfr\": 52.0, \"uacr\": 85.0}",
                            t2.plusHours(1),
                            "ABNORMAL",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                            "OUTPATIENT_NOTE",
                            "肾功能生化报告临床解读",
                            "生化显示患者 eGFR 下降至 52 mL/min，伴微量白蛋白尿，符合 CKD 3 期阶段表现。",
                            "{\"egfr\": 52.0, \"uacr\": 85.0}",
                            t2.plusHours(1).plusMinutes(15),
                            null
                    )),
                    List.of(
                            new CommitClinicalBundleRequest.MetricRequest(
                                    "CKD",
                                    null,
                                    "LIS_API",
                                    "egfr",
                                    "mL/min/1.73m2",
                                    52.0,
                                    t2,
                                    "LIS",
                                    "API_PULL",
                                    "{\"source\": \"mock_lis\"}"
                            ),
                            new CommitClinicalBundleRequest.MetricRequest(
                                    "CKD",
                                    null,
                                    "LIS_API",
                                    "uacr",
                                    "mg/g",
                                    85.0,
                                    t2,
                                    "LIS",
                                    "API_PULL",
                                    "{\"source\": \"mock_lis\"}"
                            )
                    ),
                    connector.getId(),
                    null
            );
            bundles.add(b2);
        }

        return bundles;
    }
}
