package com.yfx.clinical.disease;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MetricDefinitionRepository extends JpaRepository<MetricDefinition, Long> {
    List<MetricDefinition> findByDiseaseId(Long diseaseId);
    Optional<MetricDefinition> findByDiseaseIdAndCode(Long diseaseId, String code);
}
