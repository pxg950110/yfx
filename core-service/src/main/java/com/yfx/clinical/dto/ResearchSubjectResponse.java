package com.yfx.clinical.dto;

import com.yfx.clinical.entity.ResearchSubject;

import java.time.LocalDateTime;

/**
 * 科研入组受试者响应数据传输对象（严格剔除患者主键 ID 与个人可识别身份信息）。
 *
 * @param id 受试者主键 ID
 * @param projectId 关联科研项目 ID
 * @param subjectCode 科研受试者脱敏唯一编号（如 SUBJ-0001）
 * @param groupArm 试验分组臂
 * @param inclusionStatus 入组状态
 * @param enrolledAt 入组时间
 */
public record ResearchSubjectResponse(
        Long id,
        Long projectId,
        String subjectCode,
        String groupArm,
        String inclusionStatus,
        LocalDateTime enrolledAt
) {

    /**
     * 将受试者实体转换为脱敏后的受试者响应 DTO。
     *
     * @param subject 受试者实体
     * @return 受试者响应 DTO，若实体为空则返回 null
     */
    public static ResearchSubjectResponse from(ResearchSubject subject) {
        if (subject == null) {
            return null;
        }
        return new ResearchSubjectResponse(
                subject.getId(),
                subject.getProjectId(),
                subject.getSubjectCode(),
                subject.getGroupArm(),
                subject.getInclusionStatus(),
                subject.getEnrolledAt()
        );
    }
}
