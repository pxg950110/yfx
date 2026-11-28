package com.yfx.clinical.disease;

import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/clinical/v1/diseases")
public class DiseaseController {
    private final DiseaseTemplateRepository diseaseRepo;
    private final MetricDefinitionRepository metricDefRepo;

    public DiseaseController(DiseaseTemplateRepository diseaseRepo, MetricDefinitionRepository metricDefRepo) {
        this.diseaseRepo = diseaseRepo;
        this.metricDefRepo = metricDefRepo;
    }

    @GetMapping
    public List<DiseaseTemplate> listDiseases() {
        return diseaseRepo.findAll();
    }

    @PostMapping
    public DiseaseTemplate createDisease(@RequestBody DiseaseTemplate template) {
        return diseaseRepo.save(template);
    }

    @GetMapping("/{code}/metrics")
    public Map<String, Object> getDiseaseMetrics(@PathVariable String code) {
        DiseaseTemplate disease = diseaseRepo.findByCode(code)
                .orElseThrow(() -> new IllegalArgumentException("Unknown disease code: " + code));
        return Map.of("disease", disease, "metrics", metricDefRepo.findByDiseaseId(disease.getId()));
    }
}
