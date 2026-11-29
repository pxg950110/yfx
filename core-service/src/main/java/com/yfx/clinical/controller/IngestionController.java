package com.yfx.clinical.controller;

import com.yfx.clinical.dto.AlertEventResponse;
import com.yfx.clinical.dto.DirectMetricRequest;
import com.yfx.clinical.dto.EnrichmentReviewItemResponse;
import com.yfx.clinical.dto.MetricRecordResponse;
import com.yfx.clinical.dto.RawClinicalEventResponse;
import com.yfx.clinical.dto.RawEventRequest;
import com.yfx.clinical.dto.ReviewDecisionRequest;
import com.yfx.clinical.entity.EnrichmentReviewItem;
import com.yfx.clinical.entity.MetricRecord;
import com.yfx.clinical.entity.RawClinicalEvent;
import com.yfx.clinical.service.MetricIngestionService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 原始事件摄取、结构化审核队列与指标预警 REST 控制器。
 */
@RestController
@RequestMapping("/api/clinical/v1")
public class IngestionController {

    private static final String DEFAULT_DIRECT_SOURCE = "CLINICAL_UI";
    private static final String DEFAULT_DIRECT_SOURCE_TYPE = "MANUAL";
    private static final String DEFAULT_DIRECT_PROCESSED_BY = "DOCTOR";
    private static final String DEFAULT_EMPTY_JSON = "{}";

    private final MetricIngestionService ingestionService;

    /**
     * 构造指标摄取控制器。
     *
     * @param ingestionService 指标摄取与分析服务
     */
    public IngestionController(MetricIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    /**
     * 接收并持久化原始临床事件。
     *
     * @param req 经校验的原始事件请求 DTO
     * @return 原始事件响应 DTO
     */
    @PostMapping("/ingestion/events")
    public RawClinicalEventResponse ingestRaw(@Valid @RequestBody RawEventRequest req) {
        RawClinicalEvent event = ingestionService.recordRawEvent(
                req.sourceSystem(),
                req.externalEventId(),
                req.patientRef(),
                req.eventType(),
                req.payloadJson(),
                req.rawText()
        );
        return RawClinicalEventResponse.from(event);
    }

    /**
     * 临床端直接录入专病单项指标。
     *
     * @param req 经校验的直接录入请求 DTO
     * @return 指标记录响应 DTO
     */
    @PostMapping("/metrics/direct")
    public MetricRecordResponse recordDirect(@Valid @RequestBody DirectMetricRequest req) {
        LocalDateTime measuredAt = (req.measuredAt() == null) ? LocalDateTime.now() : req.measuredAt();
        MetricRecord record = ingestionService.commitEnrichedMetric(
                req.patientId(),
                req.diseaseCode(),
                null,
                DEFAULT_DIRECT_SOURCE,
                req.metricCode(),
                req.unit(),
                req.value(),
                measuredAt,
                DEFAULT_DIRECT_SOURCE_TYPE,
                DEFAULT_DIRECT_PROCESSED_BY,
                DEFAULT_EMPTY_JSON
        );
        return MetricRecordResponse.from(record);
    }

    /**
     * 查询所有待人工审核的结构化提取指标条目列表。
     *
     * @return 待审核条目响应列表
     */
    @GetMapping("/enrichment/reviews")
    public List<EnrichmentReviewItemResponse> pendingReviews() {
        return ingestionService.listPendingReviews()
                .stream()
                .map(EnrichmentReviewItemResponse::from)
                .toList();
    }

    /**
     * 医生/质控员审核采纳待核实指标条目并写入正式指标库。
     *
     * @param id 待审核条目 ID
     * @param req 经校验的审核确认请求 DTO
     * @return 已更新的审核条目响应 DTO
     */
    @PostMapping("/enrichment/reviews/{id}/approve")
    public EnrichmentReviewItemResponse approveReview(
            @PathVariable Long id,
            @Valid @RequestBody ReviewDecisionRequest req) {
        EnrichmentReviewItem item = ingestionService.approveReviewItem(
                id,
                req.reviewerId(),
                req.confirmedValue(),
                req.metricCode(),
                req.unit()
        );
        return EnrichmentReviewItemResponse.from(item);
    }

    /**
     * 查询当前全院未处理的指标异常预警列表。
     *
     * @return 待处理预警响应列表
     */
    @GetMapping("/alerts/pending")
    public List<AlertEventResponse> pendingAlerts() {
        return ingestionService.listPendingAlerts()
                .stream()
                .map(AlertEventResponse::from)
                .toList();
    }

    /**
     * 查询指定患者的所有标准临床指标记录，按测量时间降序排列。
     *
     * @param patientId 患者 ID
     * @return 匹配的标准指标记录响应 DTO 列表
     */
    @GetMapping({"/metrics/patient/{patientId}", "/patients/{patientId}/metrics"})
    public List<MetricRecordResponse> listPatientMetrics(@PathVariable Long patientId) {
        return ingestionService.listPatientMetrics(patientId)
                .stream()
                .map(MetricRecordResponse::from)
                .toList();
    }
}
