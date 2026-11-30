package com.yfx.clinical.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 全维临床仿真数据工厂生成请求参数。
 *
 * @param patientCount 仿真患者生成总数（默认 20，范围 1 ~ 200）
 * @param diseaseMix 专病分布组合（可选 Map/List/String，默认为 T2DM/HTN/CKD/COMORBID 均衡分布）
 * @param days 仿真历史时序跨度天数（默认 90，范围 1 ~ 365）
 * @param includeUnstructuredNotes 是否生成非结构化中文病历文书（默认 true）
 */
public record SyntheticFactoryRequest(
        @Min(value = 1, message = "仿真患者数最少为 1")
        @Max(value = 200, message = "仿真患者数最多为 200")
        Integer patientCount,

        Object diseaseMix,

        @Min(value = 1, message = "历史跨度最少为 1 天")
        @Max(value = 365, message = "历史跨度最多为 365 天")
        Integer days,

        Boolean includeUnstructuredNotes
) {
    /**
     * 便捷无参构造函数，使用全部默认参数。
     */
    public SyntheticFactoryRequest() {
        this(20, null, 90, Boolean.TRUE);
    }

    /**
     * 便捷单参构造函数。
     *
     * @param patientCount 仿真患者数
     */
    public SyntheticFactoryRequest(Integer patientCount) {
        this(patientCount, null, 90, Boolean.TRUE);
    }
}
