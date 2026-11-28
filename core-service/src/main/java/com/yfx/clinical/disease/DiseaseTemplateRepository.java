package com.yfx.clinical.disease;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface DiseaseTemplateRepository extends JpaRepository<DiseaseTemplate, Long> {
    Optional<DiseaseTemplate> findByCode(String code);
}
