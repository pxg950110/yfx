package com.yfx.clinical.controller;

import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.dto.CommitEnrichmentRequest;
import com.yfx.clinical.dto.CreateDraftRequest;
import com.yfx.clinical.dto.DeidentifiedPatientSummaryResponse;
import com.yfx.clinical.dto.EnrichmentReviewItemResponse;
import com.yfx.clinical.dto.FlagEnrichmentRequest;
import com.yfx.clinical.dto.InterventionDraftResponse;
import com.yfx.clinical.dto.MetricRecordResponse;
import com.yfx.clinical.dto.RawClinicalEventResponse;
import com.yfx.clinical.service.InternalClinicalService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 内部脱敏临床数据安全网关控制器。
 * 提供服务间脱敏患者全貌查询、干预草稿生成、待处理原始事件轮询与指标富化确认端点。
 */
@RestController
@RequestMapping("/internal/v1")
public class InternalClinicalController {

    private static final String HEADER_INTERNAL_TOKEN = "X-Internal-Service-Token";
    private static final String HEADER_ACTOR_ROLE = "X-Actor-Role";
    private static final String HEADER_ACTOR_ID = "X-Actor-Id";

    private final InternalClinicalService internalClinicalService;

    /**
     * 构造函数，注入内部临床网关服务。
     *
     * @param internalClinicalService 内部网关服务
     */
    public InternalClinicalController(InternalClinicalService internalClinicalService) {
        this.internalClinicalService = internalClinicalService;
    }

    /**
     * 查询脱敏患者全貌数据。
     *
     * @param pseudoId 脱敏虚拟患者标识
     * @param token 内部服务令牌
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 脱敏患者全貌响应
     */
    @GetMapping("/patients/{pseudoId}/summary")
    public DeidentifiedPatientSummaryResponse getDeidentifiedSummary(
            @PathVariable String pseudoId,
            @RequestHeader(value = HEADER_INTERNAL_TOKEN, required = false) String token,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        return internalClinicalService.getDeidentifiedSummary(pseudoId, token, role, actorId);
    }

    /**
     * 创建临床干预建议草稿。
     *
     * @param req 创建草稿请求参数
     * @param token 内部服务令牌
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 新建的干预草稿响应
     */
    @PostMapping("/interventions/drafts")
    public InterventionDraftResponse createDraft(
            @Valid @RequestBody CreateDraftRequest req,
            @RequestHeader(value = HEADER_INTERNAL_TOKEN, required = false) String token,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        return internalClinicalService.createDraft(req, token, role, actorId);
    }

    /**
     * 查询全院待处理原始事件列表。
     *
     * @param token 内部服务令牌
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 待处理原始事件列表
     */
    @GetMapping("/raw-events/pending")
    public List<RawClinicalEventResponse> listPendingRawEvents(
            @RequestHeader(value = HEADER_INTERNAL_TOKEN, required = false) String token,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        return internalClinicalService.listPendingRawEvents(token, role, actorId);
    }

    /**
     * 内部服务提交已富化临床指标。
     *
     * @param req 富化指标提交请求
     * @param token 内部服务令牌
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 指标记录响应
     */
    @PostMapping("/enrichment/commit")
    public MetricRecordResponse commitEnrichment(
            @Valid @RequestBody CommitEnrichmentRequest req,
            @RequestHeader(value = HEADER_INTERNAL_TOKEN, required = false) String token,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        return internalClinicalService.commitEnrichment(req, token, role, actorId);
    }

    /**
     * 内部服务将低置信度指标标记待人工审核。
     *
     * @param req 标记待审核请求
     * @param token 内部服务令牌
     * @param role 访问者角色
     * @param actorId 访问者唯一标识
     * @return 待审核条目响应
     */
    @PostMapping("/enrichment/flag")
    public EnrichmentReviewItemResponse flagEnrichment(
            @Valid @RequestBody FlagEnrichmentRequest req,
            @RequestHeader(value = HEADER_INTERNAL_TOKEN, required = false) String token,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        return internalClinicalService.flagEnrichment(req, token, role, actorId);
    }

    /**
     * 内部服务提交全维临床数据包（就诊、诊断、用药、检验、病历、指标）。
     *
     * @param req 全维临床数据包提交请求
     * @param token 内部服务令牌
     * @param role 访问者角色（仅允许 DOCTOR 或 SYSTEM）
     * @param actorId 访问者唯一标识
     * @return 提交结果元数据字典
     */
    @PostMapping("/datacenter/commit-bundle")
    public Map<String, Object> commitBundle(
            @Valid @RequestBody CommitClinicalBundleRequest req,
            @RequestHeader(value = HEADER_INTERNAL_TOKEN, required = false) String token,
            @RequestHeader(value = HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = HEADER_ACTOR_ID, required = false) String actorId) {
        return internalClinicalService.commitBundle(req, token, role, actorId);
    }
}
