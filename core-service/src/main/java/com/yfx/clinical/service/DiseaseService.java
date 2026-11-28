package com.yfx.clinical.service;

import com.yfx.clinical.dto.CreateDiseaseRequest;
import com.yfx.clinical.dto.DiseaseMetricsResponse;
import com.yfx.clinical.dto.DiseaseTemplateResponse;

import java.util.List;

/**
 * 专病知识模板与指标定义业务服务接口。
 */
public interface DiseaseService {

    /**
     * 默认模板版本号。
     */
    String DEFAULT_VERSION = "1.0.0";

    /**
     * 默认模板状态。
     */
    String DEFAULT_STATUS = "ACTIVE";

    /**
     * 获取所有疾病模板列表。
     *
     * @return 疾病模板响应列表
     */
    List<DiseaseTemplateResponse> listDiseases();

    /**
     * 创建新的疾病模板。
     *
     * @param request 疾病模板创建请求
     * @return 已保存的疾病模板响应
     */
    DiseaseTemplateResponse createDisease(CreateDiseaseRequest request);

    /**
     * 根据疾病编码查询疾病模板信息及其关联的指标定义列表。
     *
     * @param code 疾病唯一编码（如 T2DM）
     * @return 疾病模板及指标复合响应
     */
    DiseaseMetricsResponse getDiseaseMetrics(String code);
}
