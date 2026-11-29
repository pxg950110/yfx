package com.yfx.clinical.service;

import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.dto.DataCenterOverviewResponse;
import com.yfx.clinical.dto.PatientDataQualityResponse;
import com.yfx.clinical.dto.PatientDossierResponse;

import java.util.List;
import java.util.Map;

/**
 * 医疗 AI 数据中心核心服务接口。
 * 负责数据质量完整度评分、全景大盘统计、患者全维临床档案聚合以及临床数据包原子落库。
 */
public interface DataCenterService {

    /**
     * 计算指定患者的临床数据质量完整度得分（满分 100 分）。
     *
     * @param patientId 患者 ID
     * @return 患者数据质量评分响应 DTO
     */
    PatientDataQualityResponse computePatientQuality(Long patientId);

    /**
     * 批量计算全院所有患者的数据质量完整度得分（聚合查询，避免 N+1）。
     *
     * @return 患者质量评分响应列表
     */
    List<PatientDataQualityResponse> getAllPatientsQuality();

    /**
     * 获取全院临床数据中心概览大盘统计数据。
     *
     * @return 数据中心大盘响应 DTO
     */
    DataCenterOverviewResponse getOverview();

    /**
     * 获取指定患者的全维临床档案。
     *
     * @param patientId 患者 ID
     * @return 患者全维档案响应 DTO
     */
    PatientDossierResponse getPatientDossier(Long patientId);

    /**
     * 原子落库全维临床数据包，自动关联就诊并触发诊断专病候选筛查与指标超限预警。
     *
     * @param request 临床数据包提交请求
     * @return 提交结果元数据字典
     */
    Map<String, Object> commitBundle(CommitClinicalBundleRequest request);
}
