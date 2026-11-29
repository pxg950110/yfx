package com.yfx.clinical;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 数据库 Flyway 迁移与预置数据冒烟测试。
 */
@SpringBootTest
@ActiveProfiles("test")
class MigrationSmokeTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * 验证代谢专病模板与指标初始种子数据已正确插入。
     */
    @Test
    @DisplayName("代谢专病模板与指标初始种子数据应正确插入")
    void metabolicDiseaseTemplatesAndMetricsAreSeeded() {
        Integer diseaseCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM clinical.disease_template WHERE code IN ('T2DM', 'HTN')",
                Integer.class);
        Integer metricCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM clinical.metric_definition",
                Integer.class);
        Integer mappingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM clinical.metric_code_mapping",
                Integer.class);

        assertThat(diseaseCount).isEqualTo(2);
        assertThat(metricCount).isGreaterThanOrEqualTo(6);
        assertThat(mappingCount).isGreaterThanOrEqualTo(5);
    }

    /**
     * 验证所有临床专病核心业务表结构均已存在。
     */
    @Test
    @DisplayName("所有临床专病核心业务表结构均应已初始化")
    void allClinicalTablesExist() {
        List<String> tables = List.of(
                "disease_template", "metric_definition", "metric_code_mapping", "followup_plan_template",
                "raw_clinical_event", "enrichment_review_queue", "patient_profile", "patient_enrollment",
                "metric_record", "disease_feature_snapshot", "alert_event", "intervention_draft",
                "research_project", "research_crf_template", "research_subject", "research_crf_record",
                "research_audit_log", "internal_access_audit",
                "clinical_encounter", "patient_diagnosis", "medication_order", "lab_exam_report",
                "clinical_document", "data_source_connector", "data_ingestion_batch"
        );

        for (String table : tables) {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM clinical." + table,
                    Integer.class);
            assertThat(count).isNotNull();
        }
    }
}
