package com.yfx.clinical.disease;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
        assertThat(result.value()).isCloseTo(6.993, within(0.001));
    }

    @Test
    void returnsIdentityWhenAlreadyStandardCode() {
        var result = normalizationService.normalize("PATIENT_APP", "sbp", "mmHg", 138.0);
        assertThat(result.standardMetricCode()).isEqualTo("sbp");
        assertThat(result.unit()).isEqualTo("mmHg");
        assertThat(result.value()).isEqualTo(138.0);
    }

    @Test
    void rejectsNullOrBlankParameters() {
        assertThatThrownBy(() -> normalizationService.normalize(null, "GLU0", "mg/dL", 100.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sourceSystem");

        assertThatThrownBy(() -> normalizationService.normalize("  ", "GLU0", "mg/dL", 100.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sourceSystem");

        assertThatThrownBy(() -> normalizationService.normalize("HIS_LIS", null, "mg/dL", 100.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("externalCode");

        assertThatThrownBy(() -> normalizationService.normalize("HIS_LIS", "", "mg/dL", 100.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("externalCode");

        assertThatThrownBy(() -> normalizationService.normalize("HIS_LIS", "GLU0", null, 100.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sourceUnit");

        assertThatThrownBy(() -> normalizationService.normalize("HIS_LIS", "GLU0", " ", 100.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sourceUnit");
    }

    @Test
    void normalizesWithExactThreeDecimalPrecision() {
        // 100.0 * 0.0555 = 5.550
        var result = normalizationService.normalize("HIS_LIS", "GLU0", "mg/dL", 100.0);
        assertThat(result.value()).isEqualTo(5.55);
    }
}
