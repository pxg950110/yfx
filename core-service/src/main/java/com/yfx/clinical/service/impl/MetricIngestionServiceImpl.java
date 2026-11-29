package com.yfx.clinical.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.dto.NormalizedMetric;
import com.yfx.clinical.entity.AlertEvent;
import com.yfx.clinical.entity.DiseaseFeatureSnapshot;
import com.yfx.clinical.entity.DiseaseTemplate;
import com.yfx.clinical.entity.EnrichmentReviewItem;
import com.yfx.clinical.entity.MetricRecord;
import com.yfx.clinical.entity.RawClinicalEvent;
import com.yfx.clinical.repository.AlertEventRepository;
import com.yfx.clinical.repository.DiseaseFeatureSnapshotRepository;
import com.yfx.clinical.repository.DiseaseTemplateRepository;
import com.yfx.clinical.repository.EnrichmentReviewRepository;
import com.yfx.clinical.repository.MetricDefinitionRepository;
import com.yfx.clinical.repository.MetricRecordRepository;
import com.yfx.clinical.repository.RawClinicalEventRepository;
import com.yfx.clinical.service.MetricIngestionService;
import com.yfx.clinical.service.MetricNormalizationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 原始事件摄取、特征归一化、风险预警与特征快照业务实现类。
 */
@Service
public class MetricIngestionServiceImpl implements MetricIngestionService {

    private static final Logger log = LoggerFactory.getLogger(MetricIngestionServiceImpl.class);

    private static final String DEFAULT_EMPTY_JSON = "{}";
    private static final String DEFAULT_ARRAY_JSON = "[]";
    private static final String DIRECT_SOURCE_TAG = "DIRECT";
    private static final String SOURCE_MANUAL_REVIEW = "MANUAL_REVIEW";
    private static final String SOURCE_REVIEW_CONFIRMED = "REVIEW_CONFIRMED";
    private static final String PROCESSED_BY_DOCTOR = "DOCTOR";

    private final RawClinicalEventRepository rawRepo;
    private final EnrichmentReviewRepository reviewRepo;
    private final DiseaseTemplateRepository diseaseRepo;
    private final MetricDefinitionRepository metricDefRepo;
    private final MetricNormalizationService normalizationService;
    private final MetricRecordRepository metricRepo;
    private final AlertEventRepository alertRepo;
    private final DiseaseFeatureSnapshotRepository snapshotRepo;
    private final ObjectMapper objectMapper;

    /**
     * 构造指标摄取与分析服务。
     *
     * @param rawRepo 原始事件数据仓库
     * @param reviewRepo 审核队列数据仓库
     * @param diseaseRepo 疾病模板数据仓库
     * @param metricDefRepo 指标定义数据仓库
     * @param normalizationService 指标标准化服务
     * @param metricRepo 标准指标记录数据仓库
     * @param alertRepo 预警事件数据仓库
     * @param snapshotRepo 特征快照数据仓库
     * @param objectMapper JSON 序列化映射器
     */
    public MetricIngestionServiceImpl(
            RawClinicalEventRepository rawRepo,
            EnrichmentReviewRepository reviewRepo,
            DiseaseTemplateRepository diseaseRepo,
            MetricDefinitionRepository metricDefRepo,
            MetricNormalizationService normalizationService,
            MetricRecordRepository metricRepo,
            AlertEventRepository alertRepo,
            DiseaseFeatureSnapshotRepository snapshotRepo,
            ObjectMapper objectMapper) {
        this.rawRepo = rawRepo;
        this.reviewRepo = reviewRepo;
        this.diseaseRepo = diseaseRepo;
        this.metricDefRepo = metricDefRepo;
        this.normalizationService = normalizationService;
        this.metricRepo = metricRepo;
        this.alertRepo = alertRepo;
        this.snapshotRepo = snapshotRepo;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public RawClinicalEvent recordRawEvent(String sourceSystem, String externalEventId, String patientRef,
                                           String eventType, String payloadJson, String rawText) {
        if (sourceSystem == null || sourceSystem.isBlank()) {
            throw new IllegalArgumentException("sourceSystem 不能为空或空白");
        }
        if (externalEventId == null || externalEventId.isBlank()) {
            throw new IllegalArgumentException("externalEventId 不能为空或空白");
        }
        if (patientRef == null || patientRef.isBlank()) {
            throw new IllegalArgumentException("patientRef 不能为空或空白");
        }
        if (eventType == null || eventType.isBlank()) {
            throw new IllegalArgumentException("eventType 不能为空或空白");
        }

        return rawRepo.findBySourceSystemAndExternalEventId(sourceSystem, externalEventId)
                .orElseGet(() -> {
                    RawClinicalEvent event = new RawClinicalEvent();
                    event.setSourceSystem(sourceSystem);
                    event.setExternalEventId(externalEventId);
                    event.setPatientRef(patientRef);
                    event.setEventType(eventType);
                    event.setPayloadJson(payloadJson == null || payloadJson.isBlank() ? DEFAULT_EMPTY_JSON : payloadJson);
                    event.setRawText(rawText);
                    event.setProcessStatus(RawClinicalEvent.STATUS_RECEIVED);
                    event.setReceivedAt(LocalDateTime.now());
                    return rawRepo.save(event);
                });
    }

    @Override
    @Transactional
    public MetricRecord commitEnrichedMetric(Long patientId, String diseaseCode, Long rawEventId,
                                             String sourceSystem, String externalCode, String sourceUnit,
                                             double rawValue, LocalDateTime measuredAt, String source,
                                             String processedBy, String contextTagsJson) {
        if (patientId == null) {
            throw new IllegalArgumentException("patientId 不能为空");
        }
        if (diseaseCode == null || diseaseCode.isBlank()) {
            throw new IllegalArgumentException("diseaseCode 不能为空或空白");
        }

        DiseaseTemplate disease = diseaseRepo.findByCode(diseaseCode)
                .orElseThrow(() -> new IllegalArgumentException("未知疾病编码: " + diseaseCode));

        NormalizedMetric norm = normalizationService.normalize(sourceSystem, externalCode, sourceUnit, rawValue);

        LocalDateTime measureTime = (measuredAt != null) ? measuredAt : LocalDateTime.now();
        String eventTag = (rawEventId == null) ? DIRECT_SOURCE_TAG : String.valueOf(rawEventId);
        String dedupKey = patientId + ":" + disease.getId() + ":" + norm.standardMetricCode() + ":"
                + measureTime + ":" + eventTag;

        return metricRepo.findByDedupKey(dedupKey).orElseGet(() -> {
            MetricRecord rec = new MetricRecord();
            rec.setPatientId(patientId);
            rec.setDiseaseId(disease.getId());
            rec.setRawEventId(rawEventId);
            rec.setMetricCode(norm.standardMetricCode());
            rec.setValueNum(norm.value());
            rec.setUnit(norm.unit());
            rec.setContextTagsJson(contextTagsJson == null || contextTagsJson.isBlank() ? DEFAULT_EMPTY_JSON : contextTagsJson);
            rec.setMeasuredAt(measureTime);
            rec.setSource(source != null ? source : DIRECT_SOURCE_TAG);
            rec.setProcessedBy(processedBy != null ? processedBy : MetricRecord.DEFAULT_PROCESSED_BY);
            rec.setDedupKey(dedupKey);
            rec.setCreatedAt(LocalDateTime.now());
            MetricRecord saved = metricRepo.save(rec);

            evaluateAlerts(saved, disease.getId());
            recomputeSnapshot(patientId, disease.getId(), DiseaseFeatureSnapshot.DEFAULT_WINDOW_DAYS);

            if (rawEventId != null) {
                rawRepo.findById(rawEventId).ifPresent(r -> {
                    r.setProcessStatus(RawClinicalEvent.STATUS_PROCESSED);
                    rawRepo.save(r);
                });
            }
            return saved;
        });
    }

    @Override
    @Transactional
    public EnrichmentReviewItem flagForReview(Long rawEventId, Long patientId, String diseaseCode,
                                              String proposedPayloadJson, String inferredTagsJson,
                                              double confidence, String evidenceExcerpt) {
        if (rawEventId == null) {
            throw new IllegalArgumentException("rawEventId 不能为空");
        }
        if (patientId == null) {
            throw new IllegalArgumentException("patientId 不能为空");
        }
        if (diseaseCode == null || diseaseCode.isBlank()) {
            throw new IllegalArgumentException("diseaseCode 不能为空或空白");
        }

        EnrichmentReviewItem item = new EnrichmentReviewItem();
        item.setRawEventId(rawEventId);
        item.setPatientId(patientId);
        item.setDiseaseCode(diseaseCode);
        item.setProposedPayloadJson(proposedPayloadJson != null ? proposedPayloadJson : DEFAULT_EMPTY_JSON);
        item.setInferredTagsJson(inferredTagsJson == null || inferredTagsJson.isBlank() ? DEFAULT_ARRAY_JSON : inferredTagsJson);
        item.setConfidence(confidence);
        item.setEvidenceExcerpt(evidenceExcerpt);
        item.setReviewStatus(EnrichmentReviewItem.STATUS_PENDING);
        item.setCreatedAt(LocalDateTime.now());

        rawRepo.findById(rawEventId).ifPresent(r -> {
            r.setProcessStatus(RawClinicalEvent.STATUS_NEEDS_REVIEW);
            rawRepo.save(r);
        });

        return reviewRepo.save(item);
    }

    @Override
    @Transactional
    public EnrichmentReviewItem approveReviewItem(Long reviewId, String reviewerId,
                                                  double confirmedValue, String metricCode, String unit) {
        if (reviewId == null) {
            throw new IllegalArgumentException("reviewId 不能为空");
        }
        if (reviewerId == null || reviewerId.isBlank()) {
            throw new IllegalArgumentException("reviewerId 不能为空或空白");
        }

        EnrichmentReviewItem item = reviewRepo.findById(reviewId)
                .orElseThrow(() -> new IllegalArgumentException("审核条目不存在: " + reviewId));
        item.setReviewStatus(EnrichmentReviewItem.STATUS_ACCEPTED);
        item.setReviewedBy(reviewerId);
        item.setReviewedAt(LocalDateTime.now());
        reviewRepo.save(item);

        commitEnrichedMetric(
                item.getPatientId(),
                item.getDiseaseCode(),
                item.getRawEventId(),
                SOURCE_MANUAL_REVIEW,
                metricCode,
                unit,
                confirmedValue,
                LocalDateTime.now(),
                SOURCE_REVIEW_CONFIRMED,
                PROCESSED_BY_DOCTOR,
                DEFAULT_EMPTY_JSON
        );

        return item;
    }

    @Override
    @Transactional
    public DiseaseFeatureSnapshot recomputeSnapshot(Long patientId, Long diseaseId, int windowDays) {
        if (patientId == null) {
            throw new IllegalArgumentException("patientId 不能为空");
        }
        if (diseaseId == null) {
            throw new IllegalArgumentException("diseaseId 不能为空");
        }

        int actualWindowDays = (windowDays <= 0) ? DiseaseFeatureSnapshot.DEFAULT_WINDOW_DAYS : windowDays;
        LocalDateTime cutoff = LocalDateTime.now().minusDays(actualWindowDays);

        List<MetricRecord> records = metricRepo
                .findByPatientIdAndDiseaseIdAndMeasuredAtAfterOrderByMeasuredAtAsc(patientId, diseaseId, cutoff);

        Map<String, List<Double>> grouped = records.stream()
                .collect(Collectors.groupingBy(
                        MetricRecord::getMetricCode,
                        Collectors.mapping(MetricRecord::getValueNum, Collectors.toList())
                ));

        Map<String, Object> summary = new LinkedHashMap<>();
        grouped.forEach((code, vals) -> {
            if (vals != null && !vals.isEmpty()) {
                double avg = vals.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
                double roundedAvg = Math.round(avg * 100.0) / 100.0;
                double latestVal = vals.get(vals.size() - 1);
                summary.put(code, Map.of(
                        "count", vals.size(),
                        "mean", roundedAvg,
                        "latest", latestVal
                ));
            }
        });

        List<AlertEvent> pendingAlerts = alertRepo.findByPatientIdAndDiseaseIdAndStatus(patientId, diseaseId, AlertEvent.STATUS_PENDING);
        boolean hasCritical = pendingAlerts.stream()
                .anyMatch(a -> AlertEvent.SEVERITY_CRITICAL.equals(a.getSeverity()));

        String riskLevel;
        if (hasCritical) {
            riskLevel = DiseaseFeatureSnapshot.RISK_HIGH;
        } else if (!pendingAlerts.isEmpty()) {
            riskLevel = DiseaseFeatureSnapshot.RISK_MEDIUM;
        } else {
            riskLevel = DiseaseFeatureSnapshot.RISK_LOW;
        }

        DiseaseFeatureSnapshot snap = snapshotRepo
                .findByPatientIdAndDiseaseIdAndWindowDays(patientId, diseaseId, actualWindowDays)
                .orElseGet(DiseaseFeatureSnapshot::new);

        snap.setPatientId(patientId);
        snap.setDiseaseId(diseaseId);
        snap.setWindowDays(actualWindowDays);

        try {
            snap.setMetricsSummaryJson(objectMapper.writeValueAsString(summary));
        } catch (JsonProcessingException e) {
            log.error("序列化特征快照指标摘要失败, patientId={}, diseaseId={}", patientId, diseaseId, e);
            snap.setMetricsSummaryJson(DEFAULT_EMPTY_JSON);
        }

        if (snap.getDerivedTagsJson() == null) {
            snap.setDerivedTagsJson(DiseaseFeatureSnapshot.DEFAULT_DERIVED_TAGS_JSON);
        }
        snap.setRiskLevel(riskLevel);
        snap.setComputedAt(LocalDateTime.now());

        return snapshotRepo.save(snap);
    }

    @Override
    public List<EnrichmentReviewItem> listPendingReviews() {
        return reviewRepo.findByReviewStatus(EnrichmentReviewItem.STATUS_PENDING);
    }

    @Override
    public List<AlertEvent> listPendingAlerts() {
        return alertRepo.findByStatusOrderByCreatedAtDesc(AlertEvent.STATUS_PENDING);
    }

    private void evaluateAlerts(MetricRecord rec, Long diseaseId) {
        metricDefRepo.findByDiseaseIdAndCode(diseaseId, rec.getMetricCode()).ifPresent(def -> {
            String severity = null;
            String ruleCode = null;
            double value = rec.getValueNum();

            if ((def.getCriticalHigh() != null && value >= def.getCriticalHigh())
                    || (def.getCriticalLow() != null && value <= def.getCriticalLow())) {
                severity = AlertEvent.SEVERITY_CRITICAL;
                ruleCode = AlertEvent.RULE_THRESHOLD_CRITICAL;
            } else if ((def.getWarnHigh() != null && value >= def.getWarnHigh())
                    || (def.getWarnLow() != null && value <= def.getWarnLow())) {
                severity = AlertEvent.SEVERITY_WARNING;
                ruleCode = AlertEvent.RULE_THRESHOLD_WARNING;
            }

            if (severity != null) {
                AlertEvent alert = new AlertEvent();
                alert.setPatientId(rec.getPatientId());
                alert.setDiseaseId(diseaseId);
                alert.setMetricRecordId(rec.getId());
                alert.setSeverity(severity);
                alert.setRuleCode(ruleCode);
                alert.setMessage(def.getName() + "异常: " + value + " " + rec.getUnit());
                alert.setStatus(AlertEvent.STATUS_PENDING);
                alert.setCreatedAt(LocalDateTime.now());
                alertRepo.save(alert);
            }
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<MetricRecord> listPatientMetrics(Long patientId) {
        if (patientId == null) {
            return List.of();
        }
        return metricRepo.findByPatientIdOrderByMeasuredAtDesc(patientId);
    }
}
