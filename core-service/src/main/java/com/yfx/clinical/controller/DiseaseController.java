package com.yfx.clinical.controller;

import com.yfx.clinical.dto.CreateDiseaseRequest;
import com.yfx.clinical.dto.DiseaseMetricsResponse;
import com.yfx.clinical.dto.DiseaseTemplateResponse;
import com.yfx.clinical.service.DiseaseService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 疾病知识模板与指标定义 REST 控制器。
 */
@RestController
@RequestMapping("/api/clinical/v1/diseases")
public class DiseaseController {

    private final DiseaseService diseaseService;

    /**
     * 构造疾病知识模板控制器。
     *
     * @param diseaseService 专病业务服务
     */
    public DiseaseController(DiseaseService diseaseService) {
        this.diseaseService = diseaseService;
    }

    /**
     * 获取所有疾病模板列表。
     *
     * @return 疾病模板列表
     */
    @GetMapping
    public List<DiseaseTemplateResponse> listDiseases() {
        return diseaseService.listDiseases();
    }

    /**
     * 创建新的疾病模板。
     *
     * @param request 经校验的疾病模板创建请求
     * @return 已保存的疾病模板响应
     */
    @PostMapping
    public DiseaseTemplateResponse createDisease(@Valid @RequestBody CreateDiseaseRequest request) {
        return diseaseService.createDisease(request);
    }

    /**
     * 根据疾病编码查询疾病模板信息及其关联的指标定义列表。
     *
     * @param code 疾病唯一编码（如 T2DM）
     * @return 包含疾病模板及指标列表的复合响应对象
     */
    @GetMapping("/{code}/metrics")
    public DiseaseMetricsResponse getDiseaseMetrics(@PathVariable String code) {
        return diseaseService.getDiseaseMetrics(code);
    }
}
