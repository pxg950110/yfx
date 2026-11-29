package com.yfx.clinical.controller;

import com.yfx.clinical.dto.DataCenterOverviewResponse;
import com.yfx.clinical.dto.PatientDataQualityResponse;
import com.yfx.clinical.dto.PatientDossierResponse;
import com.yfx.clinical.service.DataCenterService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 医疗 AI 数据中心 REST 控制器。
 * 提供全景概览大盘、患者数据质量完整度列表及患者全维档案检索端点。
 */
@RestController
@RequestMapping("/api/clinical/v1")
public class DataCenterController {

    private final DataCenterService dataCenterService;

    /**
     * 构造函数，注入数据中心服务。
     *
     * @param dataCenterService 数据中心业务服务
     */
    public DataCenterController(DataCenterService dataCenterService) {
        this.dataCenterService = dataCenterService;
    }

    /**
     * 获取数据中心概览全景大盘统计数据。
     *
     * @return 概览大盘响应 DTO
     */
    @GetMapping("/datacenter/overview")
    public DataCenterOverviewResponse getOverview() {
        return dataCenterService.getOverview();
    }

    /**
     * 获取全院患者临床数据质量完整度评分列表。
     *
     * @return 患者质量评分列表
     */
    @GetMapping("/datacenter/quality")
    public List<PatientDataQualityResponse> getQuality() {
        return dataCenterService.getAllPatientsQuality();
    }

    /**
     * 获取指定患者的全维临床档案。
     *
     * @param patientId 患者主键 ID
     * @return 患者全维档案响应 DTO
     */
    @GetMapping("/patients/{patientId}/dossier")
    public PatientDossierResponse getPatientDossier(@PathVariable Long patientId) {
        return dataCenterService.getPatientDossier(patientId);
    }
}
