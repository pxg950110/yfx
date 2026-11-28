package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 创建科研项目请求数据传输对象。
 *
 * @param title 科研项目标题
 * @param diseaseCode 关联专病编码
 * @param piDoctorId PI主研医生ID
 * @param irbApprovalNo 伦理审查批件号（必填，禁止为空）
 * @param studyType 研究类型（如 COHORT, RCT 等）
 * @param criteriaJson 入组筛选标准 JSON 字符串
 */
public record CreateResearchProjectRequest(
        @NotBlank(message = "科研项目标题不能为空")
        String title,

        @NotBlank(message = "关联专病编码不能为空")
        String diseaseCode,

        @NotBlank(message = "PI主研医生ID不能为空")
        String piDoctorId,

        @NotBlank(message = "伦理审查批件号不能为空")
        String irbApprovalNo,

        @NotBlank(message = "研究类型不能为空")
        String studyType,

        String criteriaJson
) {
}
