package com.yfx.clinical.repository;

import com.yfx.clinical.entity.MetricDefinition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 专病指标定义数据访问仓库。
 */
public interface MetricDefinitionRepository extends JpaRepository<MetricDefinition, Long> {

    /**
     * 根据疾病模板 ID 查询关联的所有指标定义。
     *
     * @param diseaseId 疾病模板 ID
     * @return 指标定义列表
     */
    List<MetricDefinition> findByDiseaseId(Long diseaseId);

    /**
     * 根据疾病模板 ID 和指标编码查询指定指标定义。
     *
     * @param diseaseId 疾病模板 ID
     * @param code 指标编码
     * @return 匹配的指标定义 Optional 包装
     */
    Optional<MetricDefinition> findByDiseaseIdAndCode(Long diseaseId, String code);
}
