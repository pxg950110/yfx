package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 医生审核临床干预建议草稿请求数据传输对象。
 *
 * @param doctorId 审核医生员工号或唯一标识
 * @param contentJson 修改后的干预正文结构化 JSON（若为空则保持草稿原内容）
 * @param approved 审核结论（true 表示通过 APPROVED，false 表示驳回 REJECTED）
 */
public record InterventionReviewRequest(
        @NotBlank(message = "医生标识不能为空")
        String doctorId,

        String contentJson,

        @NotNull(message = "审核结果不能为空")
        Boolean approved
) {
}
