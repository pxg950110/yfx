package com.yfx.clinical.service;

import com.yfx.clinical.dto.CreateDraftRequest;
import com.yfx.clinical.dto.InterventionDraftResponse;
import com.yfx.clinical.dto.InterventionReviewRequest;

import java.util.List;

/**
 * 专病临床干预建议方案与草稿管理服务接口。
 */
public interface InterventionService {

    /**
     * 根据患者 ID 查询干预建议列表。
     * 当访问者角色为患者（PATIENT）时，要求操作者 ID 与患者 ID 匹配，并强制仅暴露已审核通过（APPROVED）的干预建议，拦截待审核草稿（DRAFT）。
     *
     * @param patientId 患者主键 ID
     * @param status 可选的草稿状态过滤（DRAFT / APPROVED / REJECTED）
     * @param actorRole 访问者角色（PATIENT / DOCTOR / SYSTEM 等）
     * @param actorId 访问者操作人 ID
     * @return 符合权限范围的干预草稿响应列表
     */
    List<InterventionDraftResponse> listDraftsByPatient(Long patientId, String status, String actorRole, String actorId);

    /**
     * 医生审核干预建议草稿，确认或修改方案内容，并标记审核通过或驳回。
     *
     * @param draftId 草稿主键 ID
     * @param request 审核请求参数
     * @return 更新后的干预草稿响应 DTO
     */
    InterventionDraftResponse reviewDraft(Long draftId, InterventionReviewRequest request);

    /**
     * 创建新的临床干预建议草稿。
     *
     * @param request 创建草稿请求参数
     * @return 新建的干预草稿响应 DTO
     */
    InterventionDraftResponse createDraft(CreateDraftRequest request);

    /**
     * 根据草稿主键 ID 获取干预草稿详情。
     *
     * @param draftId 草稿主键 ID
     * @return 干预草稿响应 DTO
     */
    InterventionDraftResponse getDraftById(Long draftId);
}
