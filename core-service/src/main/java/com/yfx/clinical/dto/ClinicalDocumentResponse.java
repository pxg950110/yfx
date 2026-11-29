package com.yfx.clinical.dto;

import com.yfx.clinical.entity.ClinicalDocument;

import java.time.LocalDateTime;

/**
 * 临床病历文书响应数据传输对象。
 *
 * @param id 文书主键 ID
 * @param patientId 患者 ID
 * @param encounterId 关联就诊记录 ID
 * @param docType 文书类型（ADMISSION/PROGRESS/DISCHARGE/OUTPATIENT_NOTE）
 * @param title 文书标题
 * @param contentText 文书正文纯文本
 * @param structuredJson AI 结构化特征抽取结果 JSON
 * @param authoredAt 文书书写签署时间
 * @param rawEventId 关联的原始事件 ID
 */
public record ClinicalDocumentResponse(
        Long id,
        Long patientId,
        Long encounterId,
        String docType,
        String title,
        String contentText,
        String structuredJson,
        LocalDateTime authoredAt,
        Long rawEventId
) {

    /**
     * 将病历文书实体转换为响应 DTO。
     *
     * @param document 文书实体
     * @return 文书响应 DTO
     */
    public static ClinicalDocumentResponse from(ClinicalDocument document) {
        if (document == null) {
            return null;
        }
        return new ClinicalDocumentResponse(
                document.getId(),
                document.getPatientId(),
                document.getEncounterId(),
                document.getDocType(),
                document.getTitle(),
                document.getContentText(),
                document.getStructuredJson(),
                document.getAuthoredAt(),
                document.getRawEventId()
        );
    }

    /**
     * 将病历文书实体转换为脱敏后的响应 DTO（抹除患者 ID，并将内容摘要截断至至多 300 字符）。
     *
     * @param document 文书实体
     * @return 脱敏后的文书响应 DTO
     */
    public static ClinicalDocumentResponse deidentifiedFrom(ClinicalDocument document) {
        if (document == null) {
            return null;
        }
        String text = document.getContentText();
        if (text != null && text.length() > 300) {
            text = text.substring(0, 300) + "...";
        }
        return new ClinicalDocumentResponse(
                document.getId(),
                null,
                document.getEncounterId(),
                document.getDocType(),
                document.getTitle(),
                text,
                document.getStructuredJson(),
                document.getAuthoredAt(),
                document.getRawEventId()
        );
    }
}
