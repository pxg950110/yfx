package com.yfx.clinical.service;

import com.yfx.clinical.dto.SyntheticFactoryRequest;
import com.yfx.clinical.dto.SyntheticFactoryResponse;

/**
 * 全维临床仿真数据工厂业务服务接口。
 * 负责批量合成具备全生命周期临床特征（就诊、诊断、医嘱、报告、病历文书、时序监测指标）的仿真患者数据集。
 */
public interface FullClinicalDataFactoryService {

    /**
     * 根据请求配置生成全维临床队列数据。
     *
     * @param request 仿真数据生成请求参数
     * @return 仿真工厂生成统计响应 DTO
     */
    SyntheticFactoryResponse generateFullCohort(SyntheticFactoryRequest request);
}
