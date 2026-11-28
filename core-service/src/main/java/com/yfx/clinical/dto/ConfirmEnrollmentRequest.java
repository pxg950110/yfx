package com.yfx.clinical.dto;

/**
 * 确认专病候选入组请求参数。
 *
 * @param customTargetsJson 个性化控制目标 JSON（可选）
 */
public record ConfirmEnrollmentRequest(
        String customTargetsJson
) {
}
