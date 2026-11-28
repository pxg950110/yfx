package com.yfx.clinical.disease;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * 疾病知识模板与指标定义 REST 控制器。
 */
@RestController
@RequestMapping("/api/clinical/v1/diseases")
public class DiseaseController {

    private final DiseaseTemplateRepository diseaseRepo;
    private final MetricDefinitionRepository metricDefRepo;

    /**
     * 构造疾病知识模板控制器。
     *
     * @param diseaseRepo 疾病知识模板数据仓库
     * @param metricDefRepo 专病指标定义数据仓库
     */
    public DiseaseController(DiseaseTemplateRepository diseaseRepo, MetricDefinitionRepository metricDefRepo) {
        this.diseaseRepo = diseaseRepo;
        this.metricDefRepo = metricDefRepo;
    }

    /**
     * 获取所有疾病模板列表。
     *
     * @return 疾病模板列表
     */
    @GetMapping
    public List<DiseaseTemplate> listDiseases() {
        return diseaseRepo.findAll();
    }

    /**
     * 创建新的疾病模板。
     *
     * @param request 经校验的疾病模板创建请求
     * @return 已保存的疾病模板实体
     */
    @PostMapping
    public DiseaseTemplate createDisease(@Valid @RequestBody CreateDiseaseRequest request) {
        DiseaseTemplate template = new DiseaseTemplate();
        template.setCode(request.code().trim());
        template.setName(request.name().trim());
        template.setVersion(request.version() != null && !request.version().isBlank() ? request.version().trim() : "1.0.0");
        template.setSkillKey(request.skillKey().trim());
        template.setScreeningRulesJson(request.screeningRulesJson().trim());
        template.setStatus(request.status() != null && !request.status().isBlank() ? request.status().trim() : "ACTIVE");
        return diseaseRepo.save(template);
    }

    /**
     * 根据疾病编码查询疾病模板信息及其关联的指标定义列表。
     *
     * @param code 疾病唯一编码（如 T2DM）
     * @return 包含疾病模板及指标列表的 Map 对象
     * @throws ResponseStatusException 当疾病编码不存在时抛出 404 异常
     */
    @GetMapping("/{code}/metrics")
    public Map<String, Object> getDiseaseMetrics(@PathVariable String code) {
        DiseaseTemplate disease = diseaseRepo.findByCode(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到该疾病编码: " + code));
        return Map.of("disease", disease, "metrics", metricDefRepo.findByDiseaseId(disease.getId()));
    }

    /**
     * 统一捕获非法参数异常并返回 HTTP 400 Bad Request。
     *
     * @param ex 捕获到的 IllegalArgumentException 异常
     * @return 错误信息响应体
     */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleIllegalArgumentException(IllegalArgumentException ex) {
        return Map.of("error", ex.getMessage() != null ? ex.getMessage() : "请求参数不合法");
    }
}
