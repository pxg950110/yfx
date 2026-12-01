package com.yfx.clinical.controller;

import com.yfx.clinical.dto.CreateConnectorRequest;
import com.yfx.clinical.dto.DataCenterOverviewResponse;
import com.yfx.clinical.dto.DataIngestionBatchResponse;
import com.yfx.clinical.dto.DataSourceConnectorResponse;
import com.yfx.clinical.dto.PatientDataQualityResponse;
import com.yfx.clinical.dto.PatientDossierResponse;
import com.yfx.clinical.dto.SyntheticFactoryRequest;
import com.yfx.clinical.dto.SyntheticFactoryResponse;
import com.yfx.clinical.service.ClinicalConnectorSyncService;
import com.yfx.clinical.service.DataCenterService;
import com.yfx.clinical.service.FullClinicalDataFactoryService;
import com.yfx.clinical.service.impl.DataCenterAccessGuard;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 医疗 AI 数据中心 REST 控制器。
 * 提供全景概览大盘、数据质量看板、患者全维档案、临床数据源连接器调度与全维仿真数据工厂端点。
 * 全部端点均要求 X-Actor-Role 为 DOCTOR 或 SYSTEM（fail-closed），并将访问写入审计日志。
 */
@RestController
@RequestMapping("/api/clinical/v1")
public class DataCenterController {

    private static final String HEADER_ACTOR_ROLE = "X-Actor-Role";
    private static final String HEADER_ACTOR_ID = "X-Actor-Id";
    private static final String ENDPOINT_OVERVIEW = "/api/clinical/v1/datacenter/overview";
    private static final String ENDPOINT_QUALITY = "/api/clinical/v1/datacenter/quality";
    private static final String ENDPOINT_DOSSIER_PREFIX = "/api/clinical/v1/patients/";
    private static final String ENDPOINT_DOSSIER_SUFFIX = "/dossier";
    private static final String ENDPOINT_CONNECTORS = "/api/clinical/v1/datacenter/connectors";
    private static final String ENDPOINT_CONNECTOR_TEST_SUFFIX = "/test";
    private static final String ENDPOINT_CONNECTOR_SYNC_SUFFIX = "/sync";
    private static final String ENDPOINT_CONNECTOR_TOGGLE_SUFFIX = "/toggle";
    private static final String ENDPOINT_BATCHES = "/api/clinical/v1/datacenter/batches";
    private static final String ENDPOINT_SYNTHETIC_FACTORY = "/api/clinical/v1/datacenter/synthetic-factory";

    private final DataCenterService dataCenterService;
    private final ClinicalConnectorSyncService connectorSyncService;
    private final FullClinicalDataFactoryService dataFactoryService;
    private final DataCenterAccessGuard accessGuard;

    /**
     * 构造函数，注入数据中心及连接器同步调度业务服务与访问安全门卫组件。
     *
     * @param dataCenterService 数据中心业务服务
     * @param connectorSyncService 连接器同步调度服务
     * @param dataFactoryService 仿真数据工厂服务
     * @param accessGuard 数据中心访问安全门卫组件
     */
    public DataCenterController(
            DataCenterService dataCenterService,
            ClinicalConnectorSyncService connectorSyncService,
            FullClinicalDataFactoryService dataFactoryService,
            DataCenterAccessGuard accessGuard) {
        this.dataCenterService = dataCenterService;
        this.connectorSyncService = connectorSyncService;
        this.dataFactoryService = dataFactoryService;
        this.accessGuard = accessGuard;
    }

    /**
     * 获取数据中心概览全景大盘统计数据。
     *
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 概览大盘响应 DTO
     */
    @GetMapping("/datacenter/overview")
    public DataCenterOverviewResponse getOverview(
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        accessGuard.verifyDoctorOrSystemRole(role);
        accessGuard.audit(role, actorId, ENDPOINT_OVERVIEW, null);
        return dataCenterService.getOverview();
    }

    /**
     * 获取全院患者临床数据质量完整度评分列表。
     *
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 患者质量评分列表
     */
    @GetMapping("/datacenter/quality")
    public List<PatientDataQualityResponse> getQuality(
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        accessGuard.verifyDoctorOrSystemRole(role);
        accessGuard.audit(role, actorId, ENDPOINT_QUALITY, null);
        return dataCenterService.getAllPatientsQuality();
    }

    /**
     * 获取指定患者的全维临床档案。
     *
     * @param patientId 患者主键 ID
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 患者全维档案响应 DTO
     */
    @GetMapping("/patients/{patientId}/dossier")
    public PatientDossierResponse getPatientDossier(
            @PathVariable Long patientId,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        accessGuard.verifyDoctorOrSystemRole(role);
        accessGuard.audit(role, actorId, ENDPOINT_DOSSIER_PREFIX + patientId + ENDPOINT_DOSSIER_SUFFIX, patientId);
        return dataCenterService.getPatientDossier(patientId);
    }

    /**
     * 获取全院配置的所有数据源连接器列表。
     *
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 数据源连接器响应列表
     */
    @GetMapping("/datacenter/connectors")
    public List<DataSourceConnectorResponse> listConnectors(
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        accessGuard.verifyDoctorOrSystemRole(role);
        accessGuard.audit(role, actorId, ENDPOINT_CONNECTORS, null);
        return connectorSyncService.listConnectors();
    }

    /**
     * 新建临床数据源连接器配置。
     *
     * @param request 创建连接器请求
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 新建的连接器响应 DTO
     */
    @PostMapping("/datacenter/connectors")
    public DataSourceConnectorResponse createConnector(
            @Valid @RequestBody CreateConnectorRequest request,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        accessGuard.verifyDoctorOrSystemRole(role);
        accessGuard.audit(role, actorId, ENDPOINT_CONNECTORS, null);
        return connectorSyncService.createConnector(request);
    }

    /**
     * 测试数据源连接器连通性。
     *
     * @param id 连接器 ID
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 诊断结果元数据
     */
    @PostMapping("/datacenter/connectors/{id}/test")
    public Map<String, Object> testConnector(
            @PathVariable Long id,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        accessGuard.verifyDoctorOrSystemRole(role);
        accessGuard.audit(role, actorId, ENDPOINT_CONNECTORS + "/" + id + ENDPOINT_CONNECTOR_TEST_SUFFIX, null);
        return connectorSyncService.testConnector(id);
    }

    /**
     * 手动触发指定连接器的增量抽取同步。
     *
     * @param id 连接器 ID
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 生成的数据接入批次响应 DTO
     */
    @PostMapping("/datacenter/connectors/{id}/sync")
    public DataIngestionBatchResponse syncConnector(
            @PathVariable Long id,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        accessGuard.verifyDoctorOrSystemRole(role);
        accessGuard.audit(role, actorId, ENDPOINT_CONNECTORS + "/" + id + ENDPOINT_CONNECTOR_SYNC_SUFFIX, null);
        return connectorSyncService.syncConnector(id);
    }

    /**
     * 切换指定连接器的启用/禁用状态。
     *
     * @param id 连接器 ID
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 更新后的连接器响应 DTO
     */
    @PatchMapping("/datacenter/connectors/{id}/toggle")
    public DataSourceConnectorResponse toggleConnector(
            @PathVariable Long id,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        accessGuard.verifyDoctorOrSystemRole(role);
        accessGuard.audit(role, actorId, ENDPOINT_CONNECTORS + "/" + id + ENDPOINT_CONNECTOR_TOGGLE_SUFFIX, null);
        return connectorSyncService.toggleConnector(id);
    }

    /**
     * 获取全院所有数据接入治理批次台账列表。
     *
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 数据接入批次列表
     */
    @GetMapping("/datacenter/batches")
    public List<DataIngestionBatchResponse> listBatches(
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        accessGuard.verifyDoctorOrSystemRole(role);
        accessGuard.audit(role, actorId, ENDPOINT_BATCHES, null);
        return connectorSyncService.listBatches();
    }

    /**
     * 触发全维临床仿真数据工厂批量生成仿真队列。
     *
     * @param request 仿真生成参数配置
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 仿真工厂生成结果统计
     */
    @PostMapping("/datacenter/synthetic-factory")
    public SyntheticFactoryResponse runSyntheticFactory(
            @Valid @RequestBody(required = false) SyntheticFactoryRequest request,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        accessGuard.verifyDoctorOrSystemRole(role);
        accessGuard.audit(role, actorId, ENDPOINT_SYNTHETIC_FACTORY, null);
        return dataFactoryService.generateFullCohort(request != null ? request : new SyntheticFactoryRequest());
    }
}
