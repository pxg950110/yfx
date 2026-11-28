package com.yfx.clinical.service;

import com.yfx.clinical.dto.NormalizedMetric;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * 临床指标编码映射与单位标准化服务单元/集成测试。
 */
@SpringBootTest
@ActiveProfiles("test")
class MetricNormalizationServiceTest {

    @Autowired
    private MetricNormalizationService normalizationService;

    /**
     * 测试血糖指标单位从 mg/dL 转换折算为 mmol/L。
     */
    @Test
    @DisplayName("血糖指标应从 mg/dL 成功转换为 mmol/L")
    void convertsMgPerDlGlucoseToMmolPerL() {
        NormalizedMetric result = normalizationService.normalize("HIS_LIS", "GLU0", "mg/dL", 126.0);
        assertThat(result.standardMetricCode()).isEqualTo("fasting_glucose");
        assertThat(result.unit()).isEqualTo("mmol/L");
        assertThat(result.value()).isCloseTo(6.993, within(0.001));
    }

    /**
     * 测试已为标准编码和单位时直接透传。
     */
    @Test
    @DisplayName("已为标准编码与单位时应保持原样透传")
    void returnsIdentityWhenAlreadyStandardCode() {
        NormalizedMetric result = normalizationService.normalize("PATIENT_APP", "sbp", "mmHg", 138.0);
        assertThat(result.standardMetricCode()).isEqualTo("sbp");
        assertThat(result.unit()).isEqualTo("mmHg");
        assertThat(result.value()).isEqualTo(138.0);
    }

    /**
     * 测试空或空白入参时抛出 IllegalArgumentException。
     */
    @Test
    @DisplayName("参数为空或空白时应抛出非法参数异常")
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

    /**
     * 测试折算数值保留三位小数精度。
     */
    @Test
    @DisplayName("数值折算应严格保留三位小数精度")
    void normalizesWithExactThreeDecimalPrecision() {
        NormalizedMetric result = normalizationService.normalize("HIS_LIS", "GLU0", "mg/dL", 100.0);
        assertThat(result.value()).isEqualTo(5.55);
    }
}
