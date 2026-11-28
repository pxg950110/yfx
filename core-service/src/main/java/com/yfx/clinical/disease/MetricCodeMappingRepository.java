package com.yfx.clinical.disease;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface MetricCodeMappingRepository extends JpaRepository<MetricCodeMapping, Long> {
    Optional<MetricCodeMapping> findBySourceSystemAndExternalCodeAndSourceUnit(
            String sourceSystem, String externalCode, String sourceUnit);
}
