package com.yfx.clinical.dto;

import com.yfx.clinical.entity.MedicationOrder;

import java.time.LocalDate;

/**
 * 用药医嘱记录响应数据传输对象。
 *
 * @param id 医嘱记录主键 ID
 * @param patientId 患者 ID
 * @param encounterId 关联就诊记录 ID
 * @param drugName 药品商品名
 * @param genericName 药品标准通用名
 * @param dosage 给药剂量规格
 * @param frequency 用药频次
 * @param route 给药途径
 * @param startDate 起始日期
 * @param endDate 终止日期
 * @param status 医嘱状态（ACTIVE/STOPPED/AI_EXTRACTED）
 * @param rawEventId 关联的原始事件 ID
 */
public record MedicationOrderResponse(
        Long id,
        Long patientId,
        Long encounterId,
        String drugName,
        String genericName,
        String dosage,
        String frequency,
        String route,
        LocalDate startDate,
        LocalDate endDate,
        String status,
        Long rawEventId
) {

    /**
     * 将用药医嘱实体转换为响应 DTO。
     *
     * @param order 医嘱实体
     * @return 医嘱响应 DTO
     */
    public static MedicationOrderResponse from(MedicationOrder order) {
        if (order == null) {
            return null;
        }
        return new MedicationOrderResponse(
                order.getId(),
                order.getPatientId(),
                order.getEncounterId(),
                order.getDrugName(),
                order.getGenericName(),
                order.getDosage(),
                order.getFrequency(),
                order.getRoute(),
                order.getStartDate(),
                order.getEndDate(),
                order.getStatus(),
                order.getRawEventId()
        );
    }

    /**
     * 将用药医嘱实体转换为脱敏后的响应 DTO（抹除患者 ID）。
     *
     * @param order 医嘱实体
     * @return 脱敏后的医嘱响应 DTO
     */
    public static MedicationOrderResponse deidentifiedFrom(MedicationOrder order) {
        if (order == null) {
            return null;
        }
        return new MedicationOrderResponse(
                order.getId(),
                null,
                order.getEncounterId(),
                order.getDrugName(),
                order.getGenericName(),
                order.getDosage(),
                order.getFrequency(),
                order.getRoute(),
                order.getStartDate(),
                order.getEndDate(),
                order.getStatus(),
                order.getRawEventId()
        );
    }
}
