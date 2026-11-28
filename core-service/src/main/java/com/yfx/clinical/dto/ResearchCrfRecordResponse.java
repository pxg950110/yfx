package com.yfx.clinical.dto;

import com.yfx.clinical.entity.ResearchCrfRecord;

import java.time.LocalDateTime;

/**
 * 临床科研 CRF（病例报告表）记录响应数据传输对象。
 *
 * @param id CRF 记录主键 ID
 * @param projectId 关联科研项目 ID
 * @param subjectId 关联受试者 ID
 * @param visitCode 访视编码
 * @param valuesJson 填报变量键值 JSON 字符串
 * @param provenanceJson 溯源信息 JSON 字符串
 * @param qcStatus 质控状态
 * @param updatedAt 最近更新时间
 */
public record ResearchCrfRecordResponse(
        Long id,
        Long projectId,
        Long subjectId,
        String visitCode,
        String valuesJson,
        String provenanceJson,
        String qcStatus,
        LocalDateTime updatedAt
) {

    /**
     * 将 CRF 实体记录转换为响应 DTO。
     *
     * @param record CRF 实体对象
     * @return CRF 记录响应 DTO，若实体为空则返回 null
     */
    public static ResearchCrfRecordResponse from(ResearchCrfRecord record) {
        if (record == null) {
            return null;
        }
        return new ResearchCrfRecordResponse(
                record.getId(),
                record.getProjectId(),
                record.getSubjectId(),
                record.getVisitCode(),
                record.getValuesJson(),
                record.getProvenanceJson(),
                record.getQcStatus(),
                record.getUpdatedAt()
        );
    }
}
