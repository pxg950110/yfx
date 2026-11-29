package com.yfx.clinical.service;

import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.dto.CommitEnrichmentRequest;
import com.yfx.clinical.dto.CreateDraftRequest;
import com.yfx.clinical.dto.DeidentifiedPatientSummaryResponse;
import com.yfx.clinical.dto.EnrichmentReviewItemResponse;
import com.yfx.clinical.dto.FlagEnrichmentRequest;
import com.yfx.clinical.dto.InterventionDraftResponse;
import com.yfx.clinical.dto.MetricRecordResponse;
import com.yfx.clinical.dto.RawClinicalEventResponse;

import java.util.List;
import java.util.Map;

/**
 * 内部脱敏临床数据安全网关服务接口。
 * 负责服务间内部调用令牌鉴权、访问者角色权限隔离、脱敏数据聚合与访问审计落库。
 */
public interface InternalClinicalService {

    /**
     * 获取患者脱敏全貌数据，严格抹除患者所有 PII 字段（姓名、手机号、精确出生日期、病历号）。
     *
     * @param pseudoId 脱敏虚拟患者标识
     * @param token 内部服务令牌
     * @param role 访问者角色（PATIENT / DOCTOR / SYSTEM / RESEARCHER 等）
     * @param actorId 访问者唯一标识
     * @return 脱敏患者全貌响应 DTO
     */
    DeidentifiedPatientSummaryResponse getDeidentifiedSummary(String pseudoId, String token, String role, String actorId);

    /**
     * 内部系统/医生生成临床干预草稿。
     *
     * @param request 创建草稿请求参数
     * @param token 内部服务令牌
     * @param role 访问者角色（仅允许 DOCTOR 或 SYSTEM）
     * @param actorId 访问者唯一标识
     * @return 新建的干预草稿响应 DTO
     */
    InterventionDraftResponse createDraft(CreateDraftRequest request, String token, String role, String actorId);

    /**
     * 查询全院待处理的原始临床事件列表。
     *
     * @param token 内部服务令牌
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 待处理原始事件响应列表
     */
    List<RawClinicalEventResponse> listPendingRawEvents(String token, String role, String actorId);

    /**
     * 提交结构化富化后的临床指标，完成入库并触发预警与快照计算。
     *
     * @param request 富化指标提交请求
     * @param token 内部服务令牌
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 新增的指标记录响应 DTO
     */
    MetricRecordResponse commitEnrichment(CommitEnrichmentRequest request, String token, String role, String actorId);

    /**
     * 将低置信度结构化富化结果推入人工审核队列。
     *
     * @param request 标记待审核请求
     * @param token 内部服务令牌
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 待人工审核条目响应 DTO
     */
    EnrichmentReviewItemResponse flagEnrichment(FlagEnrichmentRequest request, String token, String role, String actorId);

    /**
     * 内部服务原子提交全维临床数据包，自动关联就诊并触发诊断专病筛查与指标超限预警。
     *
     * @param request 临床数据包提交请求
     * @param token 内部服务令牌
     * @param role 访问者角色（仅允许 DOCTOR 或 SYSTEM）
     * @param actorId 访问者唯一标识
     * @return 提交结果元数据字典
     */
    Map<String, Object> commitBundle(CommitClinicalBundleRequest request, String token, String role, String actorId);
}
