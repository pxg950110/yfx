package com.yfx.clinical.service;

import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.entity.DataSourceConnector;

import java.util.List;

/**
 * 临床数据源抽取适配器接口。
 * 支持关系型数据库视图（HIS_DB_VIEW）、REST 接口（LIS_API）与 FHIR R4 标准服务（FHIR_R4）的增量数据抽取与全维临床数据包构建。
 */
public interface ClinicalSourceExtractor {

    /**
     * 判断当前抽取器是否支持指定数据源类型。
     *
     * @param sourceType 数据源类型标识（如 HIS_DB_VIEW/LIS_API/FHIR_R4）
     * @return 是否支持
     */
    boolean supports(String sourceType);

    /**
     * 测试外部或模拟数据源的连通性与鉴权凭据有效性。
     *
     * @param connector 数据源连接器配置实体
     * @return 连通测试诊断信息
     */
    String testConnection(DataSourceConnector connector);

    /**
     * 执行增量临床数据抽取，并转换为标准化临床数据包列表。
     *
     * @param connector 数据源连接器配置实体（含当前水位线游标）
     * @return 抽取的标准化全维临床数据包列表
     */
    List<CommitClinicalBundleRequest> extract(DataSourceConnector connector);
}
