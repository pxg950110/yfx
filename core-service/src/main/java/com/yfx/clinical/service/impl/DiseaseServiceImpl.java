package com.yfx.clinical.service.impl;

import com.yfx.clinical.dto.CreateDiseaseRequest;
import com.yfx.clinical.dto.DiseaseMetricsResponse;
import com.yfx.clinical.dto.DiseaseTemplateResponse;
import com.yfx.clinical.dto.MetricDefinitionResponse;
import com.yfx.clinical.entity.DiseaseTemplate;
import com.yfx.clinical.repository.DiseaseTemplateRepository;
import com.yfx.clinical.repository.MetricDefinitionRepository;
import com.yfx.clinical.service.DiseaseService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * 专病知识模板与指标定义业务服务实现类。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class DiseaseServiceImpl implements DiseaseService {

    private final DiseaseTemplateRepository diseaseRepo;
    private final MetricDefinitionRepository metricDefRepo;

    /**
     * 构造专病业务服务组件。
     *
     * @param diseaseRepo 疾病知识模板数据仓库
     * @param metricDefRepo 专病指标定义数据仓库
     */
    public DiseaseServiceImpl(DiseaseTemplateRepository diseaseRepo, MetricDefinitionRepository metricDefRepo) {
        this.diseaseRepo = diseaseRepo;
        this.metricDefRepo = metricDefRepo;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DiseaseTemplateResponse> listDiseases() {
        return diseaseRepo.findAll().stream()
                .map(DiseaseTemplateResponse::from)
                .toList();
    }

    @Override
    public DiseaseTemplateResponse createDisease(CreateDiseaseRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("创建疾病模板请求参数不能为空");
        }

        DiseaseTemplate template = new DiseaseTemplate();
        template.setCode(request.code().trim());
        template.setName(request.name().trim());

        if (request.version() != null && !request.version().isBlank()) {
            template.setVersion(request.version().trim());
        } else {
            template.setVersion(DEFAULT_VERSION);
        }

        template.setSkillKey(request.skillKey().trim());
        template.setScreeningRulesJson(request.screeningRulesJson().trim());

        if (request.status() != null && !request.status().isBlank()) {
            template.setStatus(request.status().trim());
        } else {
            template.setStatus(DEFAULT_STATUS);
        }

        DiseaseTemplate saved = diseaseRepo.save(template);
        return DiseaseTemplateResponse.from(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public DiseaseMetricsResponse getDiseaseMetrics(String code) {
        if (code == null || code.isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "疾病编码不能为空");
        }

        DiseaseTemplate disease = diseaseRepo.findByCode(code.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到该疾病编码: " + code));

        List<MetricDefinitionResponse> metrics = metricDefRepo.findByDiseaseId(disease.getId()).stream()
                .map(MetricDefinitionResponse::from)
                .toList();

        return new DiseaseMetricsResponse(DiseaseTemplateResponse.from(disease), metrics);
    }
}
