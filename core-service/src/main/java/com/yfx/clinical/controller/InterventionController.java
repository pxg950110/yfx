package com.yfx.clinical.controller;

import com.yfx.clinical.dto.InterventionDraftResponse;
import com.yfx.clinical.dto.InterventionReviewRequest;
import com.yfx.clinical.service.InterventionService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 专病临床干预建议方案与草稿管理接口控制器。
 */
@RestController
@RequestMapping("/api/clinical/v1/interventions")
public class InterventionController {

    private final InterventionService interventionService;

    /**
     * 构造函数，注入干预服务组件。
     *
     * @param interventionService 干预业务服务
     */
    public InterventionController(InterventionService interventionService) {
        this.interventionService = interventionService;
    }

    /**
     * 根据患者 ID 查询临床干预建议方案列表。
     *
     * @param patientId 患者 ID
     * @param status 可选状态过滤条件
     * @param actorRole 访问者角色请求头（X-Actor-Role）
     * @param actorId 访问者身份请求头（X-Actor-Id）
     * @return 干预草稿响应列表
     */
    @GetMapping("/patient/{patientId}")
    public List<InterventionDraftResponse> listByPatient(
            @PathVariable Long patientId,
            @RequestParam(required = false) String status,
            @RequestHeader(value = "X-Actor-Role", required = false) String actorRole,
            @RequestHeader(value = "X-Actor-Id", required = false) String actorId) {
        return interventionService.listDraftsByPatient(patientId, status, actorRole, actorId);
    }

    /**
     * 医生审核干预建议草稿。
     *
     * @param draftId 草稿 ID
     * @param req 审核请求参数
     * @return 审核后的干预草稿响应
     */
    @PostMapping("/{draftId}/review")
    public InterventionDraftResponse reviewDraft(
            @PathVariable Long draftId,
            @Valid @RequestBody InterventionReviewRequest req) {
        return interventionService.reviewDraft(draftId, req);
    }
}
