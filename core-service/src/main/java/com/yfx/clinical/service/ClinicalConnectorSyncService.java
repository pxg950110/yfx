package com.yfx.clinical.service;

import com.yfx.clinical.dto.CreateConnectorRequest;
import com.yfx.clinical.dto.DataIngestionBatchResponse;
import com.yfx.clinical.dto.DataSourceConnectorResponse;

import java.util.List;
import java.util.Map;

/**
 * 临床数据源连接器调度与增量同步服务接口。
 * 负责数据源接入配置生命周期管理、连通性探测、增量数据抽取调度及原始事件台账落库。
 */
public interface ClinicalConnectorSyncService {

    /**
     * 新增或注册临床数据源连接器。
     *
     * @param request 创建连接器请求 DTO
     * @return 新建的连接器响应 DTO
     */
    DataSourceConnectorResponse createConnector(CreateConnectorRequest request);

    /**
     * 获取全院配置的所有临床数据源连接器列表。
     *
     * @return 连接器响应 DTO 列表
     */
    List<DataSourceConnectorResponse> listConnectors();

    /**
     * 获取指定 ID 的连接器配置详情。
     *
     * @param id 连接器 ID
     * @return 连接器响应 DTO
     */
    DataSourceConnectorResponse getConnector(Long id);

    /**
     * 测试指定连接器的连通性。
     *
     * @param id 连接器 ID
     * @return 连通测试诊断结果元数据
     */
    Map<String, Object> testConnector(Long id);

    /**
     * 手动触发或调度执行指定连接器的单次增量同步抽取。
     *
     * @param id 连接器 ID
     * @return 生成的数据接入批次响应 DTO
     */
    DataIngestionBatchResponse syncConnector(Long id);

    /**
     * 切换指定连接器的启用/禁用状态。
     *
     * @param id 连接器 ID
     * @return 更新后的连接器响应 DTO
     */
    DataSourceConnectorResponse toggleConnector(Long id);

    /**
     * 获取全院所有数据接入治理批次台账列表。
     *
     * @return 批次响应 DTO 列表
     */
    List<DataIngestionBatchResponse> listBatches();

    /**
     * 批量调度同步所有处于启用状态的数据源连接器。
     */
    void syncAllActiveConnectors();
}
