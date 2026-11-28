package com.yfx.clinical.repository;

import com.yfx.clinical.entity.MetricCodeMapping;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 外部来源指标编码与标准指标映射数据访问仓库。
 */
public interface MetricCodeMappingRepository extends JpaRepository<MetricCodeMapping, Long> {

    /**
     * 根据来源系统、外部指标编码和来源单位查询指标映射关系。
     *
     * @param sourceSystem 来源系统标识（如 HIS_LIS）
     * @param externalCode 外部来源指标编码（如 GLU0）
     * @param sourceUnit 来源测量单位（如 mg/dL）
     * @return 匹配的指标映射 Optional 包装
     */
    Optional<MetricCodeMapping> findBySourceSystemAndExternalCodeAndSourceUnit(
            String sourceSystem, String externalCode, String sourceUnit);
}
