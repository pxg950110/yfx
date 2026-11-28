package com.yfx.clinical;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class MigrationSmokeTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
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

    @Test
    void allClinicalTablesExist() {
        java.util.List<String> tables = java.util.List.of(
                "disease_template", "metric_definition", "metric_code_mapping", "followup_plan_template",
                "raw_clinical_event", "enrichment_review_queue", "patient_profile", "patient_enrollment",
                "metric_record", "disease_feature_snapshot", "alert_event", "intervention_draft",
                "research_project", "research_crf_template", "research_subject", "research_crf_record",
                "research_audit_log", "internal_access_audit"
        );

        for (String table : tables) {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM clinical." + table,
                    Integer.class);
            assertThat(count).isNotNull();
        }
    }
}
