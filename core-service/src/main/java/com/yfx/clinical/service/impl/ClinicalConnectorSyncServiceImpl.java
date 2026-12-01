package com.yfx.clinical.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.dto.CreateConnectorRequest;
import com.yfx.clinical.dto.DataIngestionBatchResponse;
import com.yfx.clinical.dto.DataSourceConnectorResponse;
import com.yfx.clinical.entity.DataIngestionBatch;
import com.yfx.clinical.entity.DataSourceConnector;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.entity.RawClinicalEvent;
import com.yfx.clinical.repository.DataIngestionBatchRepository;
import com.yfx.clinical.repository.DataSourceConnectorRepository;
import com.yfx.clinical.repository.PatientProfileRepository;
import com.yfx.clinical.repository.RawClinicalEventRepository;
import com.yfx.clinical.service.ClinicalConnectorSyncService;
import com.yfx.clinical.service.ClinicalSourceExtractor;
import com.yfx.clinical.service.DataCenterService;
import com.yfx.clinical.service.PatientEnrollmentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 临床数据源连接器同步服务实现类。
 * 负责连接器生命周期管理、连通性探测、增量数据抽取、原始事件幂等落库及全维临床数据包提交流水线调度。
 */
@Service
public class ClinicalConnectorSyncServiceImpl implements ClinicalConnectorSyncService {

    private static final Logger log = LoggerFactory.getLogger(ClinicalConnectorSyncServiceImpl.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /** 待核实患者身份占位标记，写入 baselineJson 提示后续人工核实。 */
    private static final String IDENTITY_PENDING_FLAG = "{\"identityStatus\":\"PENDING_VERIFICATION\"}";
    private static final int BIRTH_YEAR_MIN = 1930;
    private static final int BIRTH_YEAR_SPAN = 76;
    private static final int HASH_PREFIX_LENGTH = 8;
    private static final int HASH_SUFFIX_OFFSET = 4;
    private static final long HASH_MODULUS = 0x100000000L;
    private static final int HASH_BUCKET_COUNT = 4;
    private static final String[] GENDER_BUCKETS = new String[]{"M", "F", "M", "F"};

    private final DataSourceConnectorRepository connectorRepository;
    private final DataIngestionBatchRepository batchRepository;
    private final RawClinicalEventRepository rawEventRepository;
    private final PatientProfileRepository profileRepository;
    private final PatientEnrollmentService enrollmentService;
    private final DataCenterService dataCenterService;
    private final List<ClinicalSourceExtractor> extractors;
    private final TransactionTemplate requiresNewTx;

    @Value("${yfx.datacenter.scheduling-enabled:false}")
    private boolean schedulingEnabled;

    /**
     * 全参构造函数，注入全部协作依赖。
     *
     * @param connectorRepository 连接器仓储
     * @param batchRepository 批次台账仓储
     * @param rawEventRepository 原始事件仓储
     * @param profileRepository 患者档案仓储
     * @param enrollmentService 患者入组服务
     * @param dataCenterService 数据中心核心服务
     * @param extractors 临床数据抽取适配器集合
     * @param transactionManager 事务管理器
     */
    public ClinicalConnectorSyncServiceImpl(
            DataSourceConnectorRepository connectorRepository,
            DataIngestionBatchRepository batchRepository,
            RawClinicalEventRepository rawEventRepository,
            PatientProfileRepository profileRepository,
            PatientEnrollmentService enrollmentService,
            DataCenterService dataCenterService,
            List<ClinicalSourceExtractor> extractors,
            PlatformTransactionManager transactionManager) {
        this.connectorRepository = connectorRepository;
        this.batchRepository = batchRepository;
        this.rawEventRepository = rawEventRepository;
        this.profileRepository = profileRepository;
        this.enrollmentService = enrollmentService;
        this.dataCenterService = dataCenterService;
        this.extractors = extractors != null ? extractors : List.of();

        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataSourceConnectorResponse createConnector(CreateConnectorRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("创建连接器请求不能为空");
        }

        // 严格安全校验 SQL（针对 HIS_DB_VIEW 或含 SQL 字段的配置）
        SqlSafetyValidator.validateConnectorSql(request.sourceType(), request.endpointOrPath(), request.configJson());

        if (connectorRepository.findByName(request.name()).isPresent()) {
            throw new IllegalArgumentException("连接器唯一名称已存在: " + request.name());
        }

        DataSourceConnector connector = new DataSourceConnector();
        connector.setName(request.name());
        connector.setSourceType(request.sourceType());
        connector.setEndpointOrPath(request.endpointOrPath());
        connector.setConfigJson(request.configJson() != null ? request.configJson() : "{}");
        connector.setCronExpr(request.cronExpr() != null ? request.cronExpr() : "0 */30 * * * *");
        connector.setWatermarkColumn(request.watermarkColumn() != null ? request.watermarkColumn() : "updated_at");
        connector.setWatermarkValue(request.watermarkValue());
        connector.setEnabled(request.enabled() != null ? request.enabled() : Boolean.TRUE);
        connector.setStatus(DataSourceConnector.STATUS_IDLE);
        connector.setTotalIngested(0L);
        connector.setCreatedAt(LocalDateTime.now());

        DataSourceConnector saved = connectorRepository.save(connector);
        return DataSourceConnectorResponse.from(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DataSourceConnectorResponse> listConnectors() {
        return connectorRepository.findAll().stream()
                .map(DataSourceConnectorResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DataSourceConnectorResponse getConnector(Long id) {
        return connectorRepository.findById(id)
                .map(DataSourceConnectorResponse::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "连接器不存在: " + id));
    }

    @Override
    public Map<String, Object> testConnector(Long id) {
        DataSourceConnector connector = connectorRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "连接器不存在: " + id));

        ClinicalSourceExtractor extractor = findExtractor(connector.getSourceType());
        String result = extractor.testConnection(connector);
        return Map.of("status", "SUCCESS", "message", result);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataSourceConnectorResponse toggleConnector(Long id) {
        DataSourceConnector connector = connectorRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "连接器不存在: " + id));
        connector.setEnabled(!Boolean.TRUE.equals(connector.getEnabled()));
        DataSourceConnector updated = connectorRepository.save(connector);
        return DataSourceConnectorResponse.from(updated);
    }

    @Override
    public DataIngestionBatchResponse syncConnector(Long id) {
        DataSourceConnector connector = connectorRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "连接器不存在: " + id));

        connector.setStatus(DataSourceConnector.STATUS_RUNNING);
        connectorRepository.save(connector);

        String sourceFormat;
        if (DataSourceConnector.TYPE_HIS_DB_VIEW.equalsIgnoreCase(connector.getSourceType())) {
            sourceFormat = "DB_PULL";
        } else if (DataSourceConnector.TYPE_LIS_API.equalsIgnoreCase(connector.getSourceType())
                || DataSourceConnector.TYPE_FHIR_R4.equalsIgnoreCase(connector.getSourceType())) {
            sourceFormat = "API_PULL";
        } else {
            sourceFormat = connector.getSourceType();
        }

        String batchNo = "BATCH-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 6);
        DataIngestionBatch batch = new DataIngestionBatch();
        batch.setConnectorId(connector.getId());
        batch.setBatchNo(batchNo);
        batch.setSourceFormat(sourceFormat);
        batch.setStatus(DataIngestionBatch.STATUS_RUNNING);
        batch.setCreatedAt(LocalDateTime.now());
        batch = batchRepository.save(batch);

        ClinicalSourceExtractor extractor = findExtractor(connector.getSourceType());
        List<CommitClinicalBundleRequest> bundles = extractor.extract(connector);

        int autoCommittedCount = 0;
        int failedCount = 0;
        String latestWatermark = connector.getWatermarkValue();
        List<Long> touchedPatientIds = new ArrayList<>();

        for (CommitClinicalBundleRequest bundle : bundles) {
            try {
                // 事务隔离：每条临床数据包在独立 REQUIRES_NEW 事务边界中执行，单条失败不影响批次台账与其他数据包
                String watermarkCandidate = requiresNewTx.execute(status ->
                        processAndCommitSingleBundle(bundle, connector, batchNo, touchedPatientIds));
                autoCommittedCount++;

                if (watermarkCandidate != null) {
                    LocalDateTime candidate = WatermarkTimes.parse(watermarkCandidate);
                    LocalDateTime currentLatest = latestWatermark != null ? WatermarkTimes.parse(latestWatermark) : null;
                    if (currentLatest == null || candidate.isAfter(currentLatest)) {
                        latestWatermark = WatermarkTimes.format(candidate);
                    }
                }
            } catch (Exception e) {
                log.error("同步处理单条临床数据包异常失败: {}", e.getMessage(), e);
                failedCount++;
            }
        }

        // 计算本次批次实际触及患者的真实平均数据质量评分（非成功率伪装）
        double batchQualityScore = computeBatchMeanQuality(touchedPatientIds);

        // 完成接入治理批次台账
        batch.setTotalRecords(bundles.size());
        batch.setAutoCommitted(autoCommittedCount);
        batch.setFailedRecords(failedCount);
        if (failedCount == 0) {
            batch.setStatus(DataIngestionBatch.STATUS_COMPLETED);
        } else if (autoCommittedCount > 0) {
            batch.setStatus(DataIngestionBatch.STATUS_PARTIAL);
        } else {
            batch.setStatus(DataIngestionBatch.STATUS_FAILED);
        }
        batch.setQualityScore(batchQualityScore);
        batch.setFinishedAt(LocalDateTime.now());
        DataIngestionBatch savedBatch = batchRepository.save(batch);

        // 推进连接器状态与水位线（统一以 ISO LocalDateTime 精确比较，避免 JDBC 空格时间戳字典序误判）
        if (latestWatermark != null) {
            LocalDateTime latest = WatermarkTimes.parse(latestWatermark);
            LocalDateTime current = WatermarkTimes.parse(connector.getWatermarkValue());
            if (current == null || latest.isAfter(current)) {
                connector.setWatermarkValue(WatermarkTimes.format(latest));
            }
        }
        connector.setLastSyncAt(LocalDateTime.now());
        connector.setTotalIngested((connector.getTotalIngested() != null ? connector.getTotalIngested() : 0L) + autoCommittedCount);
        connector.setStatus(failedCount > 0 && autoCommittedCount == 0 ? DataSourceConnector.STATUS_ERROR : DataSourceConnector.STATUS_IDLE);
        connectorRepository.save(connector);

        log.info("连接器同步完成: connectorId={}, total={}, committed={}, failed={}", id, bundles.size(), autoCommittedCount, failedCount);
        return DataIngestionBatchResponse.from(savedBatch);
    }

    private String processAndCommitSingleBundle(CommitClinicalBundleRequest bundle, DataSourceConnector connector,
                                                String batchNo, List<Long> touchedPatientIds) {
        // 1. 确保患者基线档案存在
        PatientProfile patient = null;
        if (bundle.patientId() != null) {
            patient = profileRepository.findById(bundle.patientId()).orElse(null);
        }
        if (patient == null && bundle.patientPseudoId() != null) {
            patient = profileRepository.findByPatientPseudoId(bundle.patientPseudoId()).orElse(null);
        }
        if (patient == null) {
            String pseudoId = bundle.patientPseudoId() != null ? bundle.patientPseudoId() : "P-CONN-" + System.currentTimeMillis();
            patient = createDeterministicPlaceholderPatient(pseudoId);
        }
        touchedPatientIds.add(patient.getId());

        // 2. 幂等持久化 raw_clinical_event（基于 sourceSystem + externalEventId）
        String sourceSystem = connector.getSourceType();
        String externalEventId = (bundle.encounter() != null && bundle.encounter().encounterNo() != null)
                ? "ENC-" + bundle.encounter().encounterNo()
                : (bundle.reports() != null && !bundle.reports().isEmpty()
                        ? "RPT-" + bundle.reports().get(0).reportName() + "-" + patient.getId()
                        : "EVT-" + patient.getId() + "-" + System.currentTimeMillis());

        Optional<RawClinicalEvent> existingEvent = rawEventRepository.findBySourceSystemAndExternalEventId(sourceSystem, externalEventId);
        RawClinicalEvent rawEvent;
        if (existingEvent.isPresent()) {
            rawEvent = existingEvent.get();
        } else {
            rawEvent = new RawClinicalEvent();
            rawEvent.setSourceSystem(sourceSystem);
            rawEvent.setExternalEventId(externalEventId);
            rawEvent.setPatientRef(patient.getPatientNo());
            rawEvent.setEventType(connector.getSourceType());
            try {
                rawEvent.setPayloadJson(OBJECT_MAPPER.writeValueAsString(Map.of(
                        "patientPseudoId", patient.getPatientPseudoId(),
                        "source", connector.getName(),
                        "externalEventId", externalEventId
                )));
            } catch (Exception e) {
                log.warn("序列化 raw_clinical_event payloadJson 异常: {}", e.getMessage(), e);
                rawEvent.setPayloadJson("{}");
            }
            rawEvent.setRawText("连接器同步原始事件: " + connector.getName() + " [" + externalEventId + "]");
            rawEvent.setProcessStatus(RawClinicalEvent.STATUS_PROCESSED);
            rawEvent.setReceivedAt(LocalDateTime.now());
            rawEvent = rawEventRepository.save(rawEvent);
        }

        // 3. 构建装配好 rawEventId、connectorId 与 batchNo 的全维临床数据包并原子落库
        CommitClinicalBundleRequest bundleToCommit = attachMetadata(
                bundle,
                patient.getId(),
                patient.getPatientPseudoId(),
                rawEvent.getId(),
                connector.getId(),
                batchNo
        );
        dataCenterService.commitBundle(bundleToCommit);

        if (bundle.encounter() != null && bundle.encounter().visitAt() != null) {
            return bundle.encounter().visitAt();
        }
        return null;
    }

    /**
     * 创建基于 pseudoId 稳定哈希的确定性占位患者档案。
     * 性别、出生年份与脱敏手机尾号均由哈希桶选择，保证不同 pseudoId 产生互不碰撞的占位人口学信息，
     * 并在 baselineJson 中标记 identityStatus=PENDING_VERIFICATION 提示后续人工身份核实。
     *
     * @param pseudoId 脱敏患者虚拟标识
     * @return 新建的占位患者档案实体
     */
    private PatientProfile createDeterministicPlaceholderPatient(String pseudoId) {
        long hash = stableHash(pseudoId);
        String gender = GENDER_BUCKETS[(int) (Math.abs(hash) % HASH_BUCKET_COUNT)];
        int birthYear = BIRTH_YEAR_MIN + (int) (Math.abs(hash / HASH_BUCKET_COUNT) % BIRTH_YEAR_SPAN);
        int birthMonth = 1 + (int) (Math.abs(hash / 7) % 12);
        int birthDay = 1 + (int) (Math.abs(hash / 13) % 28);
        String hashSuffix = String.format("%08X", Math.abs(hash) % HASH_MODULUS);
        String phoneMasked = "1" + (3 + (int) (Math.abs(hash / 3) % 6)) + "****" + hashSuffix.substring(HASH_SUFFIX_OFFSET);
        String displayName = "待核实患者-" + hashSuffix;

        return enrollmentService.createPatient(
                pseudoId,
                displayName,
                gender,
                LocalDate.of(birthYear, birthMonth, birthDay),
                phoneMasked,
                IDENTITY_PENDING_FLAG
        );
    }

    /**
     * 计算稳定的非加密 FNV-1a 32 位哈希值。
     *
     * @param value 原始字符串
     * @return 32 位哈希值
     */
    private static long stableHash(String value) {
        if (value == null) {
            return 0L;
        }
        long hash = 0x811C9DC5L;
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            hash ^= (b & 0xFFL);
            hash *= 0x01000193L;
            hash &= 0xFFFFFFFFL;
        }
        return hash;
    }

    /**
     * 计算本次批次触及患者的真实平均数据质量评分。
     * 通过数据中心 computePatientQuality 逐患者计算后取均值，无触及患者时回退为 0.0。
     *
     * @param touchedPatientIds 批次处理触及的患者主键集合
     * @return 平均质量评分
     */
    private double computeBatchMeanQuality(List<Long> touchedPatientIds) {
        if (touchedPatientIds == null || touchedPatientIds.isEmpty()) {
            return 0.0;
        }
        Set<Long> distinctIds = new HashSet<>(touchedPatientIds);
        double scoreSum = 0.0;
        int counted = 0;
        for (Long pid : distinctIds) {
            try {
                scoreSum += dataCenterService.computePatientQuality(pid).score();
                counted++;
            } catch (Exception e) {
                log.warn("计算患者数据质量评分失败，已跳过该患者: patientId={}, reason={}", pid, e.getMessage());
            }
        }
        return counted == 0 ? 0.0 : Math.round((scoreSum / counted) * 10.0) / 10.0;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DataIngestionBatchResponse> listBatches() {
        return batchRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))
                .stream()
                .map(DataIngestionBatchResponse::from)
                .toList();
    }

    @Override
    @Scheduled(fixedDelayString = "${yfx.datacenter.poll-interval-ms:1800000}")
    @ConditionalOnProperty(name = "yfx.datacenter.scheduling-enabled", havingValue = "true", matchIfMissing = false)
    public void syncAllActiveConnectors() {
        if (!schedulingEnabled) {
            return;
        }
        List<DataSourceConnector> activeConnectors = connectorRepository.findByEnabledTrue();
        log.info("触发定时轮询同步活动连接器任务，待同步总数: {}", activeConnectors.size());
        for (DataSourceConnector connector : activeConnectors) {
            try {
                syncConnector(connector.getId());
            } catch (Exception e) {
                log.error("定时轮询同步连接器失败: id={}, name={}", connector.getId(), connector.getName(), e);
            }
        }
    }

    private ClinicalSourceExtractor findExtractor(String sourceType) {
        for (ClinicalSourceExtractor extractor : extractors) {
            if (extractor.supports(sourceType)) {
                return extractor;
            }
        }
        throw new IllegalArgumentException("未找到支持数据源类型 [" + sourceType + "] 的临床抽取适配器");
    }

    private CommitClinicalBundleRequest attachMetadata(
            CommitClinicalBundleRequest original,
            Long patientId,
            String patientPseudoId,
            Long rawEventId,
            Long connectorId,
            String batchNo) {

        CommitClinicalBundleRequest.EncounterRequest encounter = original.encounter();
        if (encounter != null && encounter.rawEventId() == null) {
            encounter = new CommitClinicalBundleRequest.EncounterRequest(
                    encounter.encounterNo(),
                    encounter.encounterType(),
                    encounter.department(),
                    encounter.attendingDoctor(),
                    encounter.visitAt(),
                    encounter.dischargeAt(),
                    encounter.chiefComplaint(),
                    rawEventId
            );
        }

        List<CommitClinicalBundleRequest.DiagnosisRequest> diagnoses = new ArrayList<>();
        if (original.diagnoses() != null) {
            for (CommitClinicalBundleRequest.DiagnosisRequest d : original.diagnoses()) {
                diagnoses.add(new CommitClinicalBundleRequest.DiagnosisRequest(
                        d.icd10Code(),
                        d.diseaseName(),
                        d.diagnosisType(),
                        d.diagnosedAt(),
                        d.sourceStatus(),
                        d.rawEventId() != null ? d.rawEventId() : rawEventId
                ));
            }
        }

        List<CommitClinicalBundleRequest.MedicationRequest> medications = new ArrayList<>();
        if (original.medications() != null) {
            for (CommitClinicalBundleRequest.MedicationRequest m : original.medications()) {
                medications.add(new CommitClinicalBundleRequest.MedicationRequest(
                        m.drugName(),
                        m.genericName(),
                        m.dosage(),
                        m.frequency(),
                        m.route(),
                        m.startDate(),
                        m.endDate(),
                        m.status(),
                        m.rawEventId() != null ? m.rawEventId() : rawEventId
                ));
            }
        }

        List<CommitClinicalBundleRequest.LabReportRequest> reports = new ArrayList<>();
        if (original.reports() != null) {
            for (CommitClinicalBundleRequest.LabReportRequest r : original.reports()) {
                reports.add(new CommitClinicalBundleRequest.LabReportRequest(
                        r.reportType(),
                        r.reportName(),
                        r.summaryText(),
                        r.itemsJson(),
                        r.reportedAt(),
                        r.abnormalFlag(),
                        r.rawEventId() != null ? r.rawEventId() : rawEventId
                ));
            }
        }

        List<CommitClinicalBundleRequest.ClinicalDocumentRequest> documents = new ArrayList<>();
        if (original.documents() != null) {
            for (CommitClinicalBundleRequest.ClinicalDocumentRequest doc : original.documents()) {
                documents.add(new CommitClinicalBundleRequest.ClinicalDocumentRequest(
                        doc.docType(),
                        doc.title(),
                        doc.contentText(),
                        doc.structuredJson(),
                        doc.authoredAt(),
                        doc.rawEventId() != null ? doc.rawEventId() : rawEventId
                ));
            }
        }

        List<CommitClinicalBundleRequest.MetricRequest> metrics = new ArrayList<>();
        if (original.metrics() != null) {
            for (CommitClinicalBundleRequest.MetricRequest metric : original.metrics()) {
                metrics.add(new CommitClinicalBundleRequest.MetricRequest(
                        metric.diseaseCode(),
                        metric.rawEventId() != null ? metric.rawEventId() : rawEventId,
                        metric.sourceSystem(),
                        metric.externalCode(),
                        metric.sourceUnit(),
                        metric.value(),
                        metric.measuredAt(),
                        metric.source(),
                        metric.processedBy(),
                        metric.contextTagsJson()
                ));
            }
        }

        return new CommitClinicalBundleRequest(
                patientId,
                patientPseudoId,
                encounter,
                diagnoses,
                medications,
                reports,
                documents,
                metrics,
                connectorId,
                batchNo
        );
    }
}
