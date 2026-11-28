package com.yfx.clinical.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 医生/质控员审核采纳待核实指标请求参数。
 *
 * @param reviewerId 审核人员工号或唯一标识
 * @param confirmedValue 审核确认的指标数值
 * @param metricCode 标准指标编码
 * @param unit 最终确认的工程单位
 */
public record ReviewDecisionRequest(
        @NotBlank(message = "审核人标识不能为空")
        String reviewerId,

        @NotNull(message = "确认数值不能为空")
        Double confirmedValue,

        @NotBlank(message = "指标编码不能为空")
        String metricCode,

        @NotBlank(message = "指标单位不能为空")
        String unit
) {
}
