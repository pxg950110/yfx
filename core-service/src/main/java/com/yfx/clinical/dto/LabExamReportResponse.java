package com.yfx.clinical.dto;

import com.yfx.clinical.entity.LabExamReport;

import java.time.LocalDateTime;

/**
 * 检验检查报告响应数据传输对象。
 *
 * @param id 报告主键 ID
 * @param patientId 患者 ID
 * @param encounterId 关联就诊记录 ID
 * @param reportType 报告大类（LAB/IMAGING/ECG）
 * @param reportName 报告名称
 * @param summaryText 报告结论摘要
 * @param itemsJson 检验检查项目明细 JSON
 * @param reportedAt 出具报告时间
 * @param abnormalFlag 异常标识（NORMAL/ABNORMAL/CRITICAL）
 * @param rawEventId 关联的原始事件 ID
 */
public record LabExamReportResponse(
        Long id,
        Long patientId,
        Long encounterId,
        String reportType,
        String reportName,
        String summaryText,
        String itemsJson,
        LocalDateTime reportedAt,
        String abnormalFlag,
        Long rawEventId
) {

    /**
     * 将检验检查报告实体转换为响应 DTO。
     *
     * @param report 报告实体
     * @return 报告响应 DTO
     */
    public static LabExamReportResponse from(LabExamReport report) {
        if (report == null) {
            return null;
        }
        return new LabExamReportResponse(
                report.getId(),
                report.getPatientId(),
                report.getEncounterId(),
                report.getReportType(),
                report.getReportName(),
                report.getSummaryText(),
                report.getItemsJson(),
                report.getReportedAt(),
                report.getAbnormalFlag(),
                report.getRawEventId()
        );
    }

    /**
     * 将检验检查报告实体转换为脱敏后的响应 DTO（抹除患者 ID）。
     *
     * @param report 报告实体
     * @return 脱敏后的报告响应 DTO
     */
    public static LabExamReportResponse deidentifiedFrom(LabExamReport report) {
        if (report == null) {
            return null;
        }
        return new LabExamReportResponse(
                report.getId(),
                null,
                report.getEncounterId(),
                report.getReportType(),
                report.getReportName(),
                report.getSummaryText(),
                report.getItemsJson(),
                report.getReportedAt(),
                report.getAbnormalFlag(),
                report.getRawEventId()
        );
    }
}
