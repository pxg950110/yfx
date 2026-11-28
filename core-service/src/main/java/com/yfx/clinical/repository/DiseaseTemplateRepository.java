package com.yfx.clinical.repository;

import com.yfx.clinical.entity.DiseaseTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 疾病知识模板数据访问仓库。
 */
public interface DiseaseTemplateRepository extends JpaRepository<DiseaseTemplate, Long> {

    /**
     * 根据疾病唯一编码查询疾病模板。
     *
     * @param code 疾病编码（如 T2DM、HTN）
     * @return 匹配的疾病模板 Optional 包装
     */
    Optional<DiseaseTemplate> findByCode(String code);
}
