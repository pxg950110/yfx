package com.yfx.clinical.disease;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@SpringBootTest
@ActiveProfiles("test")
class MetricNormalizationServiceTest {

    @Autowired
    private MetricNormalizationService normalizationService;

    @Test
    void convertsMgPerDlGlucoseToMmolPerL() {
        var result = normalizationService.normalize("HIS_LIS", "GLU0", "mg/dL", 126.0);
        assertThat(result.standardMetricCode()).isEqualTo("fasting_glucose");
        assertThat(result.unit()).isEqualTo("mmol/L");
        assertThat(result.value()).isCloseTo(6.993, within(0.01));
    }

    @Test
    void returnsIdentityWhenAlreadyStandardCode() {
        var result = normalizationService.normalize("PATIENT_APP", "sbp", "mmHg", 138.0);
        assertThat(result.standardMetricCode()).isEqualTo("sbp");
        assertThat(result.unit()).isEqualTo("mmHg");
        assertThat(result.value()).isEqualTo(138.0);
    }
}
