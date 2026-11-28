package com.yfx.clinical.service;

import com.yfx.clinical.dto.CreateDiseaseRequest;
import com.yfx.clinical.dto.DiseaseMetricsResponse;
import com.yfx.clinical.dto.DiseaseTemplateResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 疾病知识模板与指标定义业务服务单元与集成测试。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DiseaseServiceTest {

    @Autowired
    private DiseaseService diseaseService;

    @Test
    @DisplayName("测试查询全部专病模板返回种子数据")
    void testListDiseases() {
        List<DiseaseTemplateResponse> diseases = diseaseService.listDiseases();
        assertThat(diseases).isNotEmpty();
        assertThat(diseases).extracting(DiseaseTemplateResponse::code)
                .contains("T2DM", "HTN");
    }

    @Test
    @DisplayName("测试创建专病模板（包含默认版本号与状态回退）")
    void testCreateDiseaseWithDefaults() {
        CreateDiseaseRequest request = new CreateDiseaseRequest(
                "TEST_DIS_1",
                "测试专病1",
                null,
                "skill-test-1",
                "{}",
                null
        );

        DiseaseTemplateResponse created = diseaseService.createDisease(request);
        assertThat(created).isNotNull();
        assertThat(created.code()).isEqualTo("TEST_DIS_1");
        assertThat(created.name()).isEqualTo("测试专病1");
        assertThat(created.version()).isEqualTo(DiseaseService.DEFAULT_VERSION);
        assertThat(created.status()).isEqualTo(DiseaseService.DEFAULT_STATUS);
    }

    @Test
    @DisplayName("测试创建专病模板入参为空抛出异常")
    void testCreateDiseaseNullThrows() {
        assertThatThrownBy(() -> diseaseService.createDisease(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("测试根据编码查询专病模板与指标定义")
    void testGetDiseaseMetrics() {
        DiseaseMetricsResponse response = diseaseService.getDiseaseMetrics("T2DM");
        assertThat(response).isNotNull();
        assertThat(response.disease()).isNotNull();
        assertThat(response.disease().code()).isEqualTo("T2DM");
        assertThat(response.metrics()).isNotEmpty();
        assertThat(response.metrics()).extracting("code")
                .contains("fasting_glucose", "postprandial_glucose", "hba1c");
    }

    @Test
    @DisplayName("测试查询不存在或空的专病编码抛出 404 异常")
    void testGetDiseaseMetricsNotFound() {
        assertThatThrownBy(() -> diseaseService.getDiseaseMetrics("NON_EXIST"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> diseaseService.getDiseaseMetrics(null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
