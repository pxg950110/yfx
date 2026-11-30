package com.yfx.clinical.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.entity.DataSourceConnector;
import com.yfx.clinical.service.ClinicalSourceExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 基于 JDBC 关系型数据库视图的临床数据抽取器实现。
 * 支持只读 SQL 安全校验、模拟 mock://his-view 抽取流以及真实数据库视图连接抽取。
 */
@Component
public class JdbcViewClinicalExtractor implements ClinicalSourceExtractor {

    private static final Logger log = LoggerFactory.getLogger(JdbcViewClinicalExtractor.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Override
    public boolean supports(String sourceType) {
        return DataSourceConnector.TYPE_HIS_DB_VIEW.equalsIgnoreCase(sourceType);
    }

    @Override
    public String testConnection(DataSourceConnector connector) {
        String endpoint = connector.getEndpointOrPath();
        if (endpoint != null && endpoint.startsWith("mock://")) {
            return "SUCCESS: Mock HIS database view connection verified (" + endpoint + ")";
        }

        SqlSafetyValidator.validateConnectorSql(connector.getSourceType(), endpoint, connector.getConfigJson());
        try {
            DriverManagerDataSource dataSource = createDataSource(connector);
            NamedParameterJdbcTemplate jdbcTemplate = new NamedParameterJdbcTemplate(dataSource);
            Integer result = jdbcTemplate.getJdbcTemplate().queryForObject("SELECT 1", Integer.class);
            return "SUCCESS: Live JDBC database view reachable, ping result=" + result;
        } catch (Exception e) {
            log.error("HIS DB VIEW 连接测试失败: {}", e.getMessage(), e);
            throw new IllegalStateException("无法连接至数据库视图端点: " + e.getMessage(), e);
        }
    }

    @Override
    public List<CommitClinicalBundleRequest> extract(DataSourceConnector connector) {
        SqlSafetyValidator.validateConnectorSql(connector.getSourceType(), connector.getEndpointOrPath(), connector.getConfigJson());

        String endpoint = connector.getEndpointOrPath();
        if (endpoint != null && endpoint.startsWith("mock://")) {
            return extractMockHisBundles(connector);
        }

        return extractLiveJdbcBundles(connector);
    }

    private List<CommitClinicalBundleRequest> extractMockHisBundles(DataSourceConnector connector) {
        List<CommitClinicalBundleRequest> bundles = new ArrayList<>();
        String watermark = connector.getWatermarkValue();

        LocalDateTime t1 = LocalDateTime.of(2026, 11, 20, 9, 30, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 11, 25, 14, 0, 0);

        // 支持模拟部分失败或全部失败场景以验证事务隔离与批次状态
        if (connector.getEndpointOrPath() != null && connector.getEndpointOrPath().contains("partial")) {
            CommitClinicalBundleRequest validBundle = new CommitClinicalBundleRequest(
                    null,
                    "P-MOCK-PARTIAL-001",
                    new CommitClinicalBundleRequest.EncounterRequest(
                            "ENC-PARTIAL-001",
                            "OUTPATIENT",
                            "内分泌科",
                            "李医生",
                            t1,
                            null,
                            "门诊初诊",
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
                            LocalDate.of(2026, 11, 20),
                            null,
                            "ACTIVE",
                            null
                    )),
                    List.of(),
                    List.of(),
                    List.of(),
                    connector.getId(),
                    null
            );
            CommitClinicalBundleRequest failingBundle = new CommitClinicalBundleRequest(
                    null,
                    "P-MOCK-FAIL-001",
                    new CommitClinicalBundleRequest.EncounterRequest(
                            null, // encounter_no 数据库非空约束将抛出 DataIntegrityViolationException
                            "OUTPATIENT",
                            "内分泌科",
                            "李医生",
                            t1.toString(),
                            null,
                            "触发数据库约束失败",
                            null
                    ),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    connector.getId(),
                    null
            );
            bundles.add(validBundle);
            bundles.add(failingBundle);
            return bundles;
        }

        if (connector.getEndpointOrPath() != null && (connector.getEndpointOrPath().contains("failing") || connector.getEndpointOrPath().contains("error"))) {
            CommitClinicalBundleRequest failingBundle = new CommitClinicalBundleRequest(
                    null,
                    "P-MOCK-FAIL-001",
                    new CommitClinicalBundleRequest.EncounterRequest(
                            null,
                            "OUTPATIENT",
                            "内分泌科",
                            "李医生",
                            t1.toString(),
                            null,
                            "触发数据库约束失败",
                            null
                    ),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    connector.getId(),
                    null
            );
            bundles.add(failingBundle);
            return bundles;
        }

        boolean include1 = (watermark == null || watermark.isBlank() || watermark.compareTo(t1.toString()) < 0);
        boolean include2 = (watermark == null || watermark.isBlank() || watermark.compareTo(t2.toString()) < 0);

        if (include1) {
            CommitClinicalBundleRequest b1 = new CommitClinicalBundleRequest(
                    null,
                    "P-MOCK-HIS-001",
                    new CommitClinicalBundleRequest.EncounterRequest(
                            "ENC-HIS-101",
                            "OUTPATIENT",
                            "内分泌科",
                            "李医生",
                            t1,
                            null,
                            "门诊初诊，空腹血糖偏高",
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
                            LocalDate.of(2026, 11, 20),
                            null,
                            "ACTIVE",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.LabReportRequest(
                            "LAB",
                            "生化全套检验",
                            "空腹血糖偏高",
                            "{\"fbg\": 7.8}",
                            t1.plusMinutes(30),
                            "ABNORMAL",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                            "OUTPATIENT_NOTE",
                            "内分泌科门诊初诊病历",
                            "患者近期体检发现空腹血糖偏高（7.8 mmol/L），伴口干口渴，给予定期监测及二甲双胍降糖治疗。",
                            "{\"fbg\": 7.8}",
                            t1.plusMinutes(45),
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.MetricRequest(
                            "T2DM",
                            null,
                            "HIS_DB_VIEW",
                            "fasting_glucose",
                            "mmol/L",
                            7.8,
                            t1.plusMinutes(15),
                            "HIS_VIEW",
                            "DB_PULL",
                            "{\"source\": \"mock\"}"
                    )),
                    connector.getId(),
                    null
            );
            bundles.add(b1);
        }

        if (include2) {
            CommitClinicalBundleRequest b2 = new CommitClinicalBundleRequest(
                    null,
                    "P-MOCK-HIS-002",
                    new CommitClinicalBundleRequest.EncounterRequest(
                            "ENC-HIS-102",
                            "OUTPATIENT",
                            "心血管内科",
                            "张医生",
                            t2,
                            null,
                            "门诊就诊，偶感晨起头晕",
                            null
                    ),
                    List.of(new CommitClinicalBundleRequest.DiagnosisRequest(
                            "I10",
                            "原发性高血压",
                            "PRIMARY",
                            t2,
                            "CONFIRMED",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.MedicationRequest(
                            "氨氯地平片",
                            "苯磺酸氨氯地平",
                            "5mg",
                            "QD",
                            "口服",
                            LocalDate.of(2026, 11, 25),
                            null,
                            "ACTIVE",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.LabReportRequest(
                            "ECG",
                            "常规心电图检查",
                            "窦性心律，正常心电图",
                            "{}",
                            t2.plusMinutes(30),
                            "NORMAL",
                            null
                    )),
                    List.of(new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                            "OUTPATIENT_NOTE",
                            "心内科初诊病历",
                            "患者自述近一周偶有晨起眩晕，就诊实测收缩压155mmHg，舒张压95mmHg，给予氨氯地平口服控制血压。",
                            "{\"sbp\": 155.0, \"dbp\": 95.0}",
                            t2.plusMinutes(45),
                            null
                    )),
                    List.of(
                            new CommitClinicalBundleRequest.MetricRequest(
                                    "HTN",
                                    null,
                                    "HIS_DB_VIEW",
                                    "sbp",
                                    "mmHg",
                                    155.0,
                                    t2.plusMinutes(15),
                                    "HIS_VIEW",
                                    "DB_PULL",
                                    "{\"source\": \"mock\"}"
                            ),
                            new CommitClinicalBundleRequest.MetricRequest(
                                    "HTN",
                                    null,
                                    "HIS_DB_VIEW",
                                    "dbp",
                                    "mmHg",
                                    95.0,
                                    t2.plusMinutes(15),
                                    "HIS_VIEW",
                                    "DB_PULL",
                                    "{\"source\": \"mock\"}"
                            )
                    ),
                    connector.getId(),
                    null
            );
            bundles.add(b2);
        }

        // 若水位线已经超越上述时间，则生成增量更新或返回空
        if (bundles.isEmpty()) {
            LocalDateTime t3 = LocalDateTime.now().minusHours(1);
            if (watermark == null || watermark.compareTo(t3.toString()) < 0) {
                CommitClinicalBundleRequest b3 = new CommitClinicalBundleRequest(
                        null,
                        "P-MOCK-HIS-001",
                        new CommitClinicalBundleRequest.EncounterRequest(
                                "ENC-HIS-103",
                                "FOLLOWUP",
                                "内分泌科",
                                "李医生",
                                t3,
                                null,
                                "门诊复查随访",
                                null
                        ),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(new CommitClinicalBundleRequest.MetricRequest(
                                "T2DM",
                                null,
                                "HIS_DB_VIEW",
                                "fasting_glucose",
                                "mmol/L",
                                6.9,
                                t3,
                                "HIS_VIEW",
                                "DB_PULL",
                                "{}"
                        )),
                        connector.getId(),
                        null
                );
                bundles.add(b3);
            }
        }

        return bundles;
    }

    private List<CommitClinicalBundleRequest> extractLiveJdbcBundles(DataSourceConnector connector) {
        String sql = extractSqlFromConfig(connector);
        if (sql == null || sql.isBlank()) {
            return Collections.emptyList();
        }
        SqlSafetyValidator.validateReadOnlySql(sql);

        try {
            DriverManagerDataSource dataSource = createDataSource(connector);
            NamedParameterJdbcTemplate jdbcTemplate = new NamedParameterJdbcTemplate(dataSource);
            String watermark = connector.getWatermarkValue() != null ? connector.getWatermarkValue() : "1970-01-01 00:00:00";
            Map<String, Object> params = Map.of(
                    "watermark", watermark,
                    "watermarkValue", watermark
            );
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, params);
            List<CommitClinicalBundleRequest> bundles = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                String patientPseudoId = String.valueOf(row.getOrDefault("patient_id", row.getOrDefault("patient_no", "P-UNKNOWN")));
                String encounterNo = String.valueOf(row.getOrDefault("encounter_no", "ENC-" + System.currentTimeMillis()));
                String visitAtStr = String.valueOf(row.getOrDefault("visit_at", row.getOrDefault("updated_at", LocalDateTime.now().toString())));

                CommitClinicalBundleRequest bundle = new CommitClinicalBundleRequest(
                        null,
                        patientPseudoId,
                        new CommitClinicalBundleRequest.EncounterRequest(
                                encounterNo,
                                "OUTPATIENT",
                                String.valueOf(row.getOrDefault("department", "全科")),
                                String.valueOf(row.getOrDefault("doctor", "门诊医生")),
                                visitAtStr,
                                null,
                                "数据库视图抽取就诊记录",
                                null
                        ),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        connector.getId(),
                        null
                );
                bundles.add(bundle);
            }
            return bundles;
        } catch (Exception e) {
            log.error("执行 JDBC 视图抽取异常: {}", e.getMessage(), e);
            throw new IllegalStateException("执行 JDBC 抽取失败: " + e.getMessage(), e);
        }
    }

    private String extractSqlFromConfig(DataSourceConnector connector) {
        if (connector.getConfigJson() != null && !connector.getConfigJson().isBlank()) {
            try {
                JsonNode node = OBJECT_MAPPER.readTree(connector.getConfigJson());
                if (node.hasNonNull("sql")) {
                    return node.get("sql").asText();
                }
            } catch (Exception e) {
                log.warn("从 configJson 提取 sql 属性异常: {}", e.getMessage(), e);
            }
        }
        return null;
    }

    private DriverManagerDataSource createDataSource(DataSourceConnector connector) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        String url = connector.getEndpointOrPath();
        dataSource.setUrl(url);

        String username = "";
        String password = "";
        String driver = null;

        if (connector.getConfigJson() != null && !connector.getConfigJson().isBlank()) {
            try {
                JsonNode node = OBJECT_MAPPER.readTree(connector.getConfigJson());
                if (node.hasNonNull("username")) {
                    username = node.get("username").asText();
                }
                if (node.hasNonNull("password")) {
                    password = node.get("password").asText();
                }
                if (node.hasNonNull("driverClassName")) {
                    driver = node.get("driverClassName").asText();
                }
            } catch (Exception e) {
                log.warn("从 configJson 提取数据源连接属性异常: {}", e.getMessage(), e);
            }
        }

        if (driver == null || driver.isBlank()) {
            if (url.startsWith("jdbc:h2:")) {
                driver = "org.h2.Driver";
            } else if (url.startsWith("jdbc:postgresql:")) {
                driver = "org.postgresql.Driver";
            } else if (url.startsWith("jdbc:mysql:")) {
                driver = "com.mysql.cj.jdbc.Driver";
            }
        }

        if (driver != null && !driver.isBlank()) {
            dataSource.setDriverClassName(driver);
        }
        dataSource.setUsername(username);
        dataSource.setPassword(password);
        return dataSource;
    }
}
