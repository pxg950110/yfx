package com.yfx.clinical.dto;

import com.yfx.clinical.entity.DiseaseTemplate;

/**
 * 专病知识模板响应数据传输对象。
 *
 * @param id 模板主键 ID
 * @param code 专病编码
 * @param name 专病名称
 * @param version 模板版本号
 * @param skillKey 智能体路由键
 * @param screeningRulesJson 筛查规则 JSON
 * @param status 模板状态
 */
public record DiseaseTemplateResponse(
        Long id,
        String code,
        String name,
        String version,
        String skillKey,
        String screeningRulesJson,
        String status
) {
    /**
     * 从专病模板实体转换为响应 DTO。
     *
     * @param entity 专病模板实体
     * @return 响应 DTO
     */
    public static DiseaseTemplateResponse from(DiseaseTemplate entity) {
        if (entity == null) {
            return null;
        }
        return new DiseaseTemplateResponse(
                entity.getId(),
                entity.getCode(),
                entity.getName(),
                entity.getVersion(),
                entity.getSkillKey(),
                entity.getScreeningRulesJson(),
                entity.getStatus()
        );
    }
}
