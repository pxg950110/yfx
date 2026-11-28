package com.yfx.clinical.disease;

import jakarta.validation.constraints.NotBlank;

/**
 * 创建疾病模板请求参数对象。
 *
 * @param code 疾病唯一标识编码（如 T2DM、HTN）
 * @param name 疾病显示名称
 * @param version 模板版本号（为空时默认 1.0.0）
 * @param skillKey 专病智能体路由键
 * @param screeningRulesJson 筛查规则 JSON 字符串
 * @param status 模板生命周期状态（为空时默认 ACTIVE）
 */
public record CreateDiseaseRequest(
        @NotBlank(message = "疾病编码不能为空")
        String code,

        @NotBlank(message = "疾病名称不能为空")
        String name,

        String version,

        @NotBlank(message = "智能体路由键不能为空")
        String skillKey,

        @NotBlank(message = "筛查规则不能为空")
        String screeningRulesJson,

        String status
) {}
