package com.yfx.clinical.dto;

import com.yfx.clinical.entity.ResearchProject;

import java.time.LocalDateTime;

/**
 * 科研项目信息响应数据传输对象。
 *
 * @param id 科研项目主键 ID
 * @param title 科研项目标题
 * @param diseaseCode 关联专病编码
 * @param piDoctorId PI主研医生ID
 * @param irbApprovalNo 伦理审查批件号
 * @param studyType 研究类型
 * @param criteriaJson 入组筛选标准 JSON 字符串
 * @param status 项目状态
 * @param createdAt 项目创建时间
 */
public record ResearchProjectResponse(
        Long id,
        String title,
        String diseaseCode,
        String piDoctorId,
        String irbApprovalNo,
        String studyType,
        String criteriaJson,
        String status,
        LocalDateTime createdAt
) {

    /**
     * 将科研项目实体转换为响应 DTO。
     *
     * @param project 科研项目实体
     * @return 科研项目响应 DTO，若实体为空则返回 null
     */
    public static ResearchProjectResponse from(ResearchProject project) {
        if (project == null) {
            return null;
        }
        return new ResearchProjectResponse(
                project.getId(),
                project.getTitle(),
                project.getDiseaseCode(),
                project.getPiDoctorId(),
                project.getIrbApprovalNo(),
                project.getStudyType(),
                project.getCriteriaJson(),
                project.getStatus(),
                project.getCreatedAt()
        );
    }
}
