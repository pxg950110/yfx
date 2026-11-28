package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 创建临床干预建议草稿请求数据传输对象。
 *
 * @param patientPseudoId 患者脱敏虚拟标识
 * @param diseaseCode 专病模板编码
 * @param sourceRunId AI 生成批次或运行标识
 * @param draftType 干预草稿业务类型（如 FOLLOWUP、DIET、MEDICATION）
 * @param contentJson 干预方案正文结构化 JSON
 * @param citationsJson 循证医学指南引文依据 JSON
 */
public record CreateDraftRequest(
        @NotBlank(message = "脱敏患者标识不能为空")
        String patientPseudoId,

        @NotBlank(message = "专病编码不能为空")
        String diseaseCode,

        String sourceRunId,

        @NotBlank(message = "草稿类型不能为空")
        String draftType,

        @NotBlank(message = "草稿内容 JSON 不能为空")
        String contentJson,

        String citationsJson
) {
}
