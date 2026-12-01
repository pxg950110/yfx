package com.yfx.clinical.service.impl;

import com.yfx.clinical.dto.CommitClinicalBundleRequest;
import com.yfx.clinical.dto.PatientDataQualityResponse;
import com.yfx.clinical.dto.SyntheticFactoryRequest;
import com.yfx.clinical.dto.SyntheticFactoryResponse;
import com.yfx.clinical.entity.DataIngestionBatch;
import com.yfx.clinical.entity.PatientProfile;
import com.yfx.clinical.repository.DataIngestionBatchRepository;
import com.yfx.clinical.service.DataCenterService;
import com.yfx.clinical.service.FullClinicalDataFactoryService;
import com.yfx.clinical.service.PatientEnrollmentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * 全维临床仿真数据工厂业务服务实现类。
 * 负责批量合成高保真、多病种（T2DM、HTN、CKD、COMORBID）全生命周期闭环临床数据。
 */
@Service
public class FullClinicalDataFactoryServiceImpl implements FullClinicalDataFactoryService {

    private static final Logger log = LoggerFactory.getLogger(FullClinicalDataFactoryServiceImpl.class);

    private final PatientEnrollmentService enrollmentService;
    private final DataCenterService dataCenterService;
    private final DataIngestionBatchRepository batchRepository;

    /**
     * 全参构造函数，注入依赖组件。
     *
     * @param enrollmentService 患者入组服务
     * @param dataCenterService 临床数据中心服务
     * @param batchRepository 数据接入批次台账仓储
     */
    public FullClinicalDataFactoryServiceImpl(
            PatientEnrollmentService enrollmentService,
            DataCenterService dataCenterService,
            DataIngestionBatchRepository batchRepository) {
        this.enrollmentService = enrollmentService;
        this.dataCenterService = dataCenterService;
        this.batchRepository = batchRepository;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SyntheticFactoryResponse generateFullCohort(SyntheticFactoryRequest request) {
        int patientCount = (request != null && request.patientCount() != null) ? request.patientCount() : 20;
        int days = (request != null && request.days() != null) ? request.days() : 90;
        boolean includeNotes = (request == null || request.includeUnstructuredNotes() == null) || request.includeUnstructuredNotes();

        if (patientCount < 1 || patientCount > 200) {
            throw new IllegalArgumentException("仿真患者数必须在 1 到 200 之间: " + patientCount);
        }
        if (days < 1 || days > 365) {
            throw new IllegalArgumentException("仿真历史天数跨度必须在 1 到 365 之间: " + days);
        }

        String[] diseaseCohort = buildDiseaseCohort(request != null ? request.diseaseMix() : null, patientCount);
        Random rng = new Random(42);
        LocalDateTime baseTime = LocalDateTime.now();

        int totalEncounters = 0;
        int totalDiagnoses = 0;
        int totalMedications = 0;
        int totalReports = 0;
        int totalDocuments = 0;
        int totalMetrics = 0;

        List<Long> createdPatientIds = new ArrayList<>();
        String batchNo = "SYN-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 6);

        for (int i = 0; i < patientCount; i++) {
            String disease = diseaseCohort[i % diseaseCohort.length];
            String patientNo = "P-SYN-" + System.currentTimeMillis() + "-" + String.format("%03d", i + 1);
            String name = "仿真患者" + (i + 1);
            String gender = (i % 2 == 0) ? "M" : "F";
            LocalDate birthDate = LocalDate.of(1955 + (i % 30), (i % 12) + 1, (i % 28) + 1);
            String phoneMasked = "138****" + String.format("%04d", (1000 + i) % 10000);

            // 1. 创建基线患者档案
            PatientProfile patient = enrollmentService.createPatient(
                    patientNo,
                    name,
                    gender,
                    birthDate,
                    phoneMasked,
                    "{\"bmi\": 24.5, \"smoke\": false, \"drink\": false}"
            );
            createdPatientIds.add(patient.getId());

            // 2. 专病纳管入组
            enrollPatientToDisease(patient.getId(), disease);

            // 3. 生成 2-4 次历史就诊及关联临床事件包
            int encounterCount = 2 + (i % 3); // 2, 3 或 4 次
            for (int encIdx = 0; encIdx < encounterCount; encIdx++) {
                int dayOffset = days - (encIdx * (days / encounterCount));
                LocalDateTime visitTime = baseTime.minusDays(dayOffset).plusHours(encIdx * 2);

                String encounterNo = "ENC-SYN-" + patient.getId() + "-" + (encIdx + 1);
                String encType = (encIdx == 0) ? "OUTPATIENT" : ((encIdx == 1) ? "FOLLOWUP" : "OUTPATIENT");
                String dept = getDepartmentByDisease(disease);
                String doctor = "主任医师-" + disease;
                String complaint = getChiefComplaint(disease, encIdx);

                CommitClinicalBundleRequest.EncounterRequest encounter = new CommitClinicalBundleRequest.EncounterRequest(
                        encounterNo,
                        encType,
                        dept,
                        doctor,
                        visitTime,
                        null,
                        complaint,
                        null
                );
                totalEncounters++;

                // 诊断（首诊出具完整诊断）
                List<CommitClinicalBundleRequest.DiagnosisRequest> diagnoses = new ArrayList<>();
                if (encIdx == 0) {
                    diagnoses = buildDiagnoses(disease, visitTime);
                    totalDiagnoses += diagnoses.size();
                }

                // 医嘱
                List<CommitClinicalBundleRequest.MedicationRequest> medications = new ArrayList<>();
                if (encIdx == 0) {
                    medications = buildMedications(disease, visitTime.toLocalDate());
                    totalMedications += medications.size();
                }

                // 检验检查报告
                List<CommitClinicalBundleRequest.LabReportRequest> reports = buildReports(disease, visitTime, encIdx);
                totalReports += reports.size();

                // 病历文书（根据配置开关生成）
                List<CommitClinicalBundleRequest.ClinicalDocumentRequest> documents = new ArrayList<>();
                if (includeNotes) {
                    documents = buildDocuments(disease, visitTime, encIdx, name);
                    totalDocuments += documents.size();
                }

                // 指标流（每次就诊生成相应生理生化指标）
                List<CommitClinicalBundleRequest.MetricRequest> metrics = buildMetrics(disease, visitTime, rng);
                totalMetrics += metrics.size();

                CommitClinicalBundleRequest bundle = new CommitClinicalBundleRequest(
                        patient.getId(),
                        patient.getPatientPseudoId(),
                        encounter,
                        diagnoses,
                        medications,
                        reports,
                        documents,
                        metrics,
                        null,
                        batchNo
                );

                dataCenterService.commitBundle(bundle);
            }
        }

        // 计算全景质量均分
        double scoreSum = 0.0;
        for (Long pid : createdPatientIds) {
            PatientDataQualityResponse quality = dataCenterService.computePatientQuality(pid);
            scoreSum += quality.score();
        }
        double avgQualityScore = createdPatientIds.isEmpty() ? 0.0 : Math.round((scoreSum / createdPatientIds.size()) * 10.0) / 10.0;

        // 登记接入治理批次台账
        DataIngestionBatch batch = new DataIngestionBatch();
        batch.setBatchNo(batchNo);
        batch.setSourceFormat("SYNTHETIC");
        batch.setTotalRecords(patientCount);
        batch.setAutoCommitted(patientCount);
        batch.setFlaggedReview(0);
        batch.setFailedRecords(0);
        batch.setQualityScore(avgQualityScore);
        batch.setStatus(DataIngestionBatch.STATUS_COMPLETED);
        batch.setCreatedAt(LocalDateTime.now());
        batch.setFinishedAt(LocalDateTime.now());
        batchRepository.save(batch);

        log.info("全维仿真数据工厂生成成功: patients={}, encounters={}, diagnoses={}, meds={}, reports={}, docs={}, metrics={}, avgQuality={}",
                patientCount, totalEncounters, totalDiagnoses, totalMedications, totalReports, totalDocuments, totalMetrics, avgQualityScore);

        return new SyntheticFactoryResponse(
                patientCount,
                totalEncounters,
                totalDiagnoses,
                totalMedications,
                totalReports,
                totalDocuments,
                totalMetrics,
                batchNo,
                avgQualityScore
        );
    }

    /**
     * 根据病种混合配置构建本次生成队列的病种序列。
     * 支持 Map（病种编码 -> 数量/权重）或 "T2DM:0.4,HTN:0.4,CKD:0.2" 字符串格式，按权重加权分配各病种名额；
     * 配置缺失或非法时回退为 T2DM/HTN/CKD/COMORBID 均衡轮转。
     *
     * @param diseaseMix 病种混合配置（可为 null）
     * @param patientCount 本次生成的患者总数
     * @return 长度为 patientCount 的病种编码序列
     */
    private String[] buildDiseaseCohort(Object diseaseMix, int patientCount) {
        Map<String, Double> weights = parseDiseaseMix(diseaseMix);
        String[] cohort = new String[patientCount];
        if (weights == null || weights.isEmpty()) {
            String[] defaultCohort = new String[]{"T2DM", "HTN", "CKD", "COMORBID"};
            for (int i = 0; i < patientCount; i++) {
                cohort[i] = defaultCohort[i % defaultCohort.length];
            }
            return cohort;
        }

        // 加权名额分配（最大余额法），保证名额总和恒等于 patientCount
        List<String> codes = new ArrayList<>(weights.keySet());
        List<Double> ratios = new ArrayList<>(weights.values());
        double totalWeight = 0.0;
        for (Double r : ratios) {
            totalWeight += r;
        }
        double[] quotas = new double[codes.size()];
        int[] seats = new int[codes.size()];
        double allocatedFloorSum = 0.0;
        for (int i = 0; i < codes.size(); i++) {
            double exact = (totalWeight > 0 ? ratios.get(i) / totalWeight : 0) * patientCount;
            quotas[i] = exact;
            seats[i] = (int) Math.floor(exact);
            allocatedFloorSum += seats[i];
        }
        int remaining = (int) Math.round(patientCount - allocatedFloorSum);
        while (remaining > 0) {
            int best = 0;
            for (int i = 1; i < quotas.length; i++) {
                if (quotas[i] - seats[i] > quotas[best] - seats[best]) {
                    best = i;
                }
            }
            seats[best]++;
            remaining--;
        }

        int idx = 0;
        for (int i = 0; i < codes.size(); i++) {
            for (int s = 0; s < seats[i] && idx < patientCount; s++) {
                cohort[idx++] = codes.get(i);
            }
        }
        // 兜底填充（权重极端或舍入误差导致名额不足时）
        while (idx < patientCount) {
            cohort[idx] = cohort[idx - 1];
            idx++;
        }
        return cohort;
    }

    /**
     * 解析病种混合配置为 病种编码 -> 权重 有序映射。
     * 支持 Map 对象与逗号分隔 "T2DM:0.4,HTN:0.4" 字符串两种输入，非法配置返回 null。
     *
     * @param diseaseMix 病种混合配置对象
     * @return 有序权重映射；配置缺失或非法时为 null
     */
    @SuppressWarnings("unchecked")
    private Map<String, Double> parseDiseaseMix(Object diseaseMix) {
        if (diseaseMix == null) {
            return null;
        }

        LinkedHashMap<String, Double> result = new LinkedHashMap<>();
        try {
            if (diseaseMix instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> entry : ((Map<Object, Object>) map).entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null) {
                        continue;
                    }
                    double weight = Double.parseDouble(String.valueOf(entry.getValue()));
                    if (weight > 0) {
                        result.put(String.valueOf(entry.getKey()).trim().toUpperCase(Locale.ROOT), weight);
                    }
                }
            } else {
                String text = String.valueOf(diseaseMix).trim();
                if (text.isEmpty()) {
                    return null;
                }
                for (String part : text.split("[,，;；]")) {
                    if (part.isBlank()) {
                        continue;
                    }
                    String[] kv = part.split("[:：]");
                    if (kv.length != 2) {
                        return null;
                    }
                    double weight = Double.parseDouble(kv[1].trim());
                    if (weight > 0) {
                        result.put(kv[0].trim().toUpperCase(Locale.ROOT), weight);
                    } else {
                        return null;
                    }
                }
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return result.isEmpty() ? null : result;
    }

    private void enrollPatientToDisease(Long patientId, String disease) {
        if ("COMORBID".equalsIgnoreCase(disease)) {
            enrollmentService.enrollDirect(patientId, "T2DM", "DOC-SYN", "{}");
            enrollmentService.enrollDirect(patientId, "HTN", "DOC-SYN", "{}");
            enrollmentService.enrollDirect(patientId, "CKD", "DOC-SYN", "{}");
        } else {
            enrollmentService.enrollDirect(patientId, disease, "DOC-SYN", "{}");
        }
    }

    private String getDepartmentByDisease(String disease) {
        return switch (disease.toUpperCase()) {
            case "T2DM" -> "内分泌科";
            case "HTN" -> "心血管内科";
            case "CKD" -> "肾脏内科";
            case "COMORBID" -> "慢病综合门诊";
            default -> "全科医学科";
        };
    }

    private String getChiefComplaint(String disease, int encIdx) {
        if (encIdx > 0) {
            return "慢病定期随访复查，自述按时服药";
        }
        return switch (disease.toUpperCase()) {
            case "T2DM" -> "多饮、多食、多尿伴消瘦近1月，体检血糖偏高";
            case "HTN" -> "间断性晨起后枕部胀痛、头晕2周，诊室实测血压增高";
            case "CKD" -> "双下肢轻度对称性水肿伴夜尿增多2月，小便泡沫增多";
            case "COMORBID" -> "高血压糖尿病史5年，近期复查肾功能异常伴水肿";
            default -> "常规慢病初诊筛查";
        };
    }

    private List<CommitClinicalBundleRequest.DiagnosisRequest> buildDiagnoses(String disease, LocalDateTime time) {
        List<CommitClinicalBundleRequest.DiagnosisRequest> list = new ArrayList<>();
        switch (disease.toUpperCase()) {
            case "T2DM" -> list.add(new CommitClinicalBundleRequest.DiagnosisRequest("E11.9", "2型糖尿病", "PRIMARY", time, "CONFIRMED", null));
            case "HTN" -> list.add(new CommitClinicalBundleRequest.DiagnosisRequest("I10", "原发性高血压", "PRIMARY", time, "CONFIRMED", null));
            case "CKD" -> list.add(new CommitClinicalBundleRequest.DiagnosisRequest("N18.3", "慢性肾脏病3期", "PRIMARY", time, "CONFIRMED", null));
            case "COMORBID" -> {
                list.add(new CommitClinicalBundleRequest.DiagnosisRequest("E11.2+", "2型糖尿病伴肾并发症", "PRIMARY", time, "CONFIRMED", null));
                list.add(new CommitClinicalBundleRequest.DiagnosisRequest("I10", "原发性高血压", "COMORBIDITY", time, "CONFIRMED", null));
                list.add(new CommitClinicalBundleRequest.DiagnosisRequest("N18.3", "慢性肾脏病3期", "COMORBIDITY", time, "CONFIRMED", null));
            }
            default -> list.add(new CommitClinicalBundleRequest.DiagnosisRequest("R69", "健康查体", "PRIMARY", time, "CONFIRMED", null));
        }
        return list;
    }

    private List<CommitClinicalBundleRequest.MedicationRequest> buildMedications(String disease, LocalDate date) {
        List<CommitClinicalBundleRequest.MedicationRequest> list = new ArrayList<>();
        switch (disease.toUpperCase()) {
            case "T2DM" -> {
                list.add(new CommitClinicalBundleRequest.MedicationRequest("二甲双胍片", "盐酸二甲双胍", "0.5g", "TID", "口服", date, null, "ACTIVE", null));
                list.add(new CommitClinicalBundleRequest.MedicationRequest("达格列净片", "达格列净", "10mg", "QD", "口服", date, null, "ACTIVE", null));
            }
            case "HTN" -> {
                list.add(new CommitClinicalBundleRequest.MedicationRequest("苯磺酸氨氯地平片", "氨氯地平", "5mg", "QD", "口服", date, null, "ACTIVE", null));
                list.add(new CommitClinicalBundleRequest.MedicationRequest("氯沙坦钾片", "氯沙坦钾", "50mg", "QD", "口服", date, null, "ACTIVE", null));
            }
            case "CKD" -> {
                list.add(new CommitClinicalBundleRequest.MedicationRequest("氯沙坦钾片", "氯沙坦钾", "50mg", "QD", "口服", date, null, "ACTIVE", null));
                list.add(new CommitClinicalBundleRequest.MedicationRequest("碳酸氢钠片", "碳酸氢钠", "0.5g", "TID", "口服", date, null, "ACTIVE", null));
            }
            case "COMORBID" -> {
                list.add(new CommitClinicalBundleRequest.MedicationRequest("二甲双胍片", "盐酸二甲双胍", "0.5g", "TID", "口服", date, null, "ACTIVE", null));
                list.add(new CommitClinicalBundleRequest.MedicationRequest("苯磺酸氨氯地平片", "氨氯地平", "5mg", "QD", "口服", date, null, "ACTIVE", null));
                list.add(new CommitClinicalBundleRequest.MedicationRequest("氯沙坦钾片", "氯沙坦钾", "50mg", "QD", "口服", date, null, "ACTIVE", null));
            }
            default -> list.add(new CommitClinicalBundleRequest.MedicationRequest("复合维生素B片", "复合维生素B", "1片", "TID", "口服", date, null, "ACTIVE", null));
        }
        return list;
    }

    private List<CommitClinicalBundleRequest.LabReportRequest> buildReports(String disease, LocalDateTime time, int encIdx) {
        List<CommitClinicalBundleRequest.LabReportRequest> list = new ArrayList<>();
        String flag = (encIdx == 0) ? "ABNORMAL" : "NORMAL";
        switch (disease.toUpperCase()) {
            case "T2DM" -> list.add(new CommitClinicalBundleRequest.LabReportRequest(
                    "LAB", "血糖及糖化血红蛋白测定", "空腹血糖 7.9mmol/L，HbA1c 7.6%", "{\"fbg\": 7.9, \"hba1c\": 7.6}", time.plusMinutes(40), flag, null
            ));
            case "HTN" -> list.add(new CommitClinicalBundleRequest.LabReportRequest(
                    "ECG", "12导联同步心电图", "窦性心动，ST-T改变", "{}", time.plusMinutes(30), flag, null
            ));
            case "CKD" -> list.add(new CommitClinicalBundleRequest.LabReportRequest(
                    "LAB", "肾功能全套及微量白蛋白", "eGFR 54.0 mL/min/1.73m2, UACR 82.0 mg/g", "{\"egfr\": 54.0, \"uacr\": 82.0}", time.plusMinutes(45), flag, null
            ));
            case "COMORBID" -> list.add(new CommitClinicalBundleRequest.LabReportRequest(
                    "LAB", "慢病多系统实验室联合筛查", "血糖血脂及肾小球滤过率轻中度异常", "{\"fbg\": 8.1, \"egfr\": 55.0}", time.plusMinutes(50), flag, null
            ));
            default -> list.add(new CommitClinicalBundleRequest.LabReportRequest(
                    "LAB", "血常规检查", "各项指标大致正常", "{}", time.plusMinutes(30), "NORMAL", null
            ));
        }
        return list;
    }

    private List<CommitClinicalBundleRequest.ClinicalDocumentRequest> buildDocuments(String disease, LocalDateTime time, int encIdx, String patientName) {
        List<CommitClinicalBundleRequest.ClinicalDocumentRequest> list = new ArrayList<>();
        String docType = (encIdx == 0) ? "OUTPATIENT_NOTE" : "PROGRESS";
        String title = (encIdx == 0) ? (disease + " 专病门诊初诊病历") : (disease + " 慢病规范化随访记录");
        String content = "患者 " + patientName + "，诊断为 " + disease + "。本次临床表现平稳，已告知治疗目标与规范用药，拟定定期门诊复查与生活方式干预。";
        list.add(new CommitClinicalBundleRequest.ClinicalDocumentRequest(docType, title, content, "{\"disease\": \"" + disease + "\"}", time.plusHours(1), null));
        return list;
    }

    private List<CommitClinicalBundleRequest.MetricRequest> buildMetrics(String disease, LocalDateTime time, Random rng) {
        List<CommitClinicalBundleRequest.MetricRequest> list = new ArrayList<>();
        switch (disease.toUpperCase()) {
            case "T2DM" -> {
                double fbg = Math.round((5.8 + rng.nextDouble() * 4.5) * 10.0) / 10.0;
                double hba1c = Math.round((6.5 + rng.nextDouble() * 2.5) * 10.0) / 10.0;
                list.add(new CommitClinicalBundleRequest.MetricRequest("T2DM", null, "SYNTHETIC", "fasting_glucose", "mmol/L", fbg, time, "FACTORY", "SYNTHETIC", "{}"));
                list.add(new CommitClinicalBundleRequest.MetricRequest("T2DM", null, "SYNTHETIC", "hba1c", "%", hba1c, time, "FACTORY", "SYNTHETIC", "{}"));
            }
            case "HTN" -> {
                double sbp = Math.round(125 + rng.nextDouble() * 40);
                double dbp = Math.round(78 + rng.nextDouble() * 24);
                list.add(new CommitClinicalBundleRequest.MetricRequest("HTN", null, "SYNTHETIC", "sbp", "mmHg", sbp, time, "FACTORY", "SYNTHETIC", "{}"));
                list.add(new CommitClinicalBundleRequest.MetricRequest("HTN", null, "SYNTHETIC", "dbp", "mmHg", dbp, time, "FACTORY", "SYNTHETIC", "{}"));
            }
            case "CKD" -> {
                double egfr = Math.round((42 + rng.nextDouble() * 28) * 10.0) / 10.0;
                double uacr = Math.round((40 + rng.nextDouble() * 120) * 10.0) / 10.0;
                list.add(new CommitClinicalBundleRequest.MetricRequest("CKD", null, "SYNTHETIC", "egfr", "mL/min/1.73m2", egfr, time, "FACTORY", "SYNTHETIC", "{}"));
                list.add(new CommitClinicalBundleRequest.MetricRequest("CKD", null, "SYNTHETIC", "uacr", "mg/g", uacr, time, "FACTORY", "SYNTHETIC", "{}"));
            }
            case "COMORBID" -> {
                double fbg = Math.round((6.0 + rng.nextDouble() * 3.5) * 10.0) / 10.0;
                double sbp = Math.round(130 + rng.nextDouble() * 35);
                double dbp = Math.round(80 + rng.nextDouble() * 20);
                double egfr = Math.round((45 + rng.nextDouble() * 25) * 10.0) / 10.0;
                double uacr = Math.round((50 + rng.nextDouble() * 100) * 10.0) / 10.0;
                list.add(new CommitClinicalBundleRequest.MetricRequest("T2DM", null, "SYNTHETIC", "fasting_glucose", "mmol/L", fbg, time, "FACTORY", "SYNTHETIC", "{}"));
                list.add(new CommitClinicalBundleRequest.MetricRequest("HTN", null, "SYNTHETIC", "sbp", "mmHg", sbp, time, "FACTORY", "SYNTHETIC", "{}"));
                list.add(new CommitClinicalBundleRequest.MetricRequest("HTN", null, "SYNTHETIC", "dbp", "mmHg", dbp, time, "FACTORY", "SYNTHETIC", "{}"));
                list.add(new CommitClinicalBundleRequest.MetricRequest("CKD", null, "SYNTHETIC", "egfr", "mL/min/1.73m2", egfr, time, "FACTORY", "SYNTHETIC", "{}"));
                list.add(new CommitClinicalBundleRequest.MetricRequest("CKD", null, "SYNTHETIC", "uacr", "mg/g", uacr, time, "FACTORY", "SYNTHETIC", "{}"));
            }
            default -> list.add(new CommitClinicalBundleRequest.MetricRequest("GENERAL", null, "SYNTHETIC", "fasting_glucose", "mmol/L", 5.5, time, "FACTORY", "SYNTHETIC", "{}"));
        }
        return list;
    }
}
