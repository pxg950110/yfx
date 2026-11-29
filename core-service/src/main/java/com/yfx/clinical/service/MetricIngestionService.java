package com.yfx.clinical.service;

import com.yfx.clinical.entity.AlertEvent;
import com.yfx.clinical.entity.DiseaseFeatureSnapshot;
import com.yfx.clinical.entity.EnrichmentReviewItem;
import com.yfx.clinical.entity.MetricRecord;
import com.yfx.clinical.entity.RawClinicalEvent;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 原始事件摄取、指标标准化归一、风险预警与特征快照计算业务服务接口。
 */
public interface MetricIngestionService {

    /**
     * 接收并持久化原始临床事件，具有基于 (sourceSystem, externalEventId) 的幂等性。
     *
     * @param sourceSystem 数据源系统
     * @param externalEventId 外部事件唯一标识
     * @param patientRef 患者院内标识
     * @param eventType 事件类型（如 LAB、EMR、DEVICE）
     * @param payloadJson 结构化载荷 JSON
     * @param rawText 原始自由文本
     * @return 原始事件实体
     */
    RawClinicalEvent recordRawEvent(String sourceSystem, String externalEventId, String patientRef,
                                    String eventType, String payloadJson, String rawText);

    /**
     * 提交结构化富化后的临床指标，完成标准化转换、去重、指标入库、同步异常预警评估以及滑动快照刷新。
     *
     * @param patientId 患者 ID
     * @param diseaseCode 专病模板编码（如 T2DM、HTN）
     * @param rawEventId 关联的原始事件 ID（若为直接手工录入可为空）
     * @param sourceSystem 数据源系统标识
     * @param externalCode 外部指标编码
     * @param sourceUnit 原始工程单位
     * @param rawValue 原始数值
     * @param measuredAt 测量时间
     * @param source 数据来源类型说明
     * @param processedBy 处理通道（如 RULE、AGENT、DOCTOR）
     * @param contextTagsJson 上下文标签 JSON
     * @return 持久化的指标记录实体
     */
    MetricRecord commitEnrichedMetric(Long patientId, String diseaseCode, Long rawEventId,
                                      String sourceSystem, String externalCode, String sourceUnit,
                                      double rawValue, LocalDateTime measuredAt, String source,
                                      String processedBy, String contextTagsJson);

    /**
     * 当 AI 解析或外部抽取置信度不足时，将事件指标推荐标记并推入人工审核队列。
     *
     * @param rawEventId 原始事件 ID
     * @param patientId 患者 ID
     * @param diseaseCode 专病模板编码
     * @param proposedPayloadJson 推荐提取的结构化载荷 JSON
     * @param inferredTagsJson 提取标签列表 JSON
     * @param confidence 提取置信度（0.0 ~ 1.0）
     * @param evidenceExcerpt 原文证据摘录
     * @return 新建的待审核条目
     */
    EnrichmentReviewItem flagForReview(Long rawEventId, Long patientId, String diseaseCode,
                                       String proposedPayloadJson, String inferredTagsJson,
                                       double confidence, String evidenceExcerpt);

    /**
     * 医生/质控员审核通过待审核队列中的指标，确认最终数值并写入标准指标库。
     *
     * @param reviewId 审核条目 ID
     * @param reviewerId 审核人标识
     * @param confirmedValue 确认后的数值
     * @param metricCode 标准指标编码
     * @param unit 指标工程单位
     * @return 更新后的审核条目实体
     */
    EnrichmentReviewItem approveReviewItem(Long reviewId, String reviewerId,
                                           double confirmedValue, String metricCode, String unit);

    /**
     * 重新计算并刷新患者专病的滑动时间窗口特征快照。
     *
     * @param patientId 患者 ID
     * @param diseaseId 专病模板 ID
     * @param windowDays 滑动窗口天数
     * @return 刷新后的特征快照实体
     */
    DiseaseFeatureSnapshot recomputeSnapshot(Long patientId, Long diseaseId, int windowDays);

    /**
     * 获取当前处于待审核状态的人工审核条目列表。
     *
     * @return 待审核条目列表
     */
    List<EnrichmentReviewItem> listPendingReviews();

    /**
     * 获取全院待处理的指标异常预警列表，按时间倒序排列。
     *
     * @return 待处理预警事件列表
     */
    List<AlertEvent> listPendingAlerts();

    /**
     * 获取指定患者的所有标准指标记录，按测量时间降序排列。
     *
     * @param patientId 患者 ID
     * @return 匹配的标准指标记录列表
     */
    List<MetricRecord> listPatientMetrics(Long patientId);
}
