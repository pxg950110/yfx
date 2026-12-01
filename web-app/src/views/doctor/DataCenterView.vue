<script setup lang="ts">
import { ref, reactive, computed, onMounted } from "vue";
import { useRouter } from "vue-router";
import { ElMessage } from "element-plus";
import {
  DataLine,
  Connection,
  Cpu,
  MagicStick,
  Refresh,
  Plus,
  UploadFilled,
  Check,
  Warning,
  Tickets,
  TrendCharts,
} from "@element-plus/icons-vue";
import {
  clinicalApi,
  type DataCenterOverviewResponse,
  type PatientDataQualityResponse,
  type DataSourceConnectorResponse,
  type DataIngestionBatchResponse,
  type SyntheticFactoryResponse,
  type CreateConnectorRequest,
} from "@/api/clinical";
import {
  aiApi,
  type ExtractPreviewResponse,
  type CommitExtractedResponse,
} from "@/api/ai";

const router = useRouter();

const activeTab = ref("overview");
const loading = ref(false);

// Overview state
const overview = ref<DataCenterOverviewResponse>({
  totalPatients: 0,
  totalEncounters: 0,
  totalDiagnoses: 0,
  totalMedications: 0,
  totalReports: 0,
  totalDocuments: 0,
  averageQualityScore: 0,
  missingDomainCounts: {},
});

const qualityList = ref<PatientDataQualityResponse[]>([]);
const qualityFilterDomain = ref("");
const qualityMinScore = ref<number | "">("");

const filteredQualityList = computed(() => {
  return qualityList.value.filter((item) => {
    if (qualityMinScore.value !== "" && item.score < Number(qualityMinScore.value)) {
      return false;
    }
    if (
      qualityFilterDomain.value &&
      (!item.missingDomains || !item.missingDomains.includes(qualityFilterDomain.value))
    ) {
      return false;
    }
    return true;
  });
});

// Connectors state
const connectors = ref<DataSourceConnectorResponse[]>([]);
const batches = ref<DataIngestionBatchResponse[]>([]);
const showCreateConnectorDialog = ref(false);

const connectorForm = reactive<CreateConnectorRequest>({
  name: "",
  sourceType: "HIS_DB_VIEW",
  endpointOrPath: "",
  configJson: "{}",
  cronExpr: "0 0 * * * ?",
  watermarkColumn: "updated_at",
  watermarkValue: "",
  enabled: true,
});

/**
 * 将连接器创建表单全部字段重置为默认值。
 */
function resetConnectorForm(): void {
  connectorForm.name = "";
  connectorForm.sourceType = "HIS_DB_VIEW";
  connectorForm.endpointOrPath = "";
  connectorForm.configJson = "{}";
  connectorForm.cronExpr = "0 0 * * * ?";
  connectorForm.watermarkColumn = "updated_at";
  connectorForm.watermarkValue = "";
  connectorForm.enabled = true;
}

/**
 * 连接器运行状态映射至 Element Plus 标签语义色（IDLE->info / RUNNING->warning / ERROR->danger / ACTIVE->success）。
 */
const CONNECTOR_STATUS_TAG_TYPES: Record<string, "info" | "warning" | "danger" | "success" | "primary"> = {
  IDLE: "info",
  RUNNING: "warning",
  ERROR: "danger",
  ACTIVE: "success",
};

function connectorStatusTagType(status: string): "info" | "warning" | "danger" | "success" | "primary" {
  return CONNECTOR_STATUS_TAG_TYPES[status] ?? "info";
}

/**
 * 打开新建连接器弹窗并重置表单。
 */
function openCreateConnectorDialog(): void {
  resetConnectorForm();
  showCreateConnectorDialog.value = true;
}

// Multimodal upload state
const uploadDiseaseCode = ref("T2DM");
const uploadPatientId = ref<number | "">("");
const uploadFile = ref<File | null>(null);
const uploadLoading = ref(false);
const importResult = ref<any | null>(null);

// AI Governance workbench state
const govPatientId = ref<number | "">("");
const govDiseaseCode = ref("T2DM");
const rawText = ref("");
const previewLoading = ref(false);
const commitLoading = ref(false);
const previewResult = ref<ExtractPreviewResponse | null>(null);
const commitResult = ref<CommitExtractedResponse | null>(null);

// Synthetic factory state
const factoryLoading = ref(false);
const factoryForm = reactive({
  patientCount: 10,
  days: 90,
  diseaseMix: "T2DM:0.4,HTN:0.4,CKD:0.2",
  includeUnstructuredNotes: true,
});
const factoryResult = ref<SyntheticFactoryResponse | null>(null);

// Methods: Load Data
async function loadOverviewAndQuality() {
  try {
    const [ov, ql] = await Promise.all([
      clinicalApi.getDataCenterOverview().catch(() => ({
        totalPatients: 0,
        totalEncounters: 0,
        totalDiagnoses: 0,
        totalMedications: 0,
        totalReports: 0,
        totalDocuments: 0,
        averageQualityScore: 0,
        missingDomainCounts: {},
      })),
      clinicalApi.listDataQuality().catch(() => []),
    ]);
    overview.value = ov;
    qualityList.value = ql;
  } catch (err: any) {
    ElMessage.error("加载数据中心概览失败: " + (err.message || "未知错误"));
  }
}

async function loadConnectorsAndBatches() {
  try {
    const [conn, bt] = await Promise.all([
      clinicalApi.listConnectors().catch(() => []),
      clinicalApi.listBatches().catch(() => []),
    ]);
    connectors.value = conn;
    batches.value = bt;
  } catch (err: any) {
    ElMessage.error("加载连接器及批次台账失败: " + (err.message || "未知错误"));
  }
}

async function refreshAll() {
  loading.value = true;
  await Promise.all([loadOverviewAndQuality(), loadConnectorsAndBatches()]);
  loading.value = false;
}

function navigateToPatient(patientId: number) {
  router.push(`/doctor/patients/${patientId}`);
}

// Methods: Connectors
async function handleTestConnector(id: number) {
  try {
    const res = await clinicalApi.testConnector(id);
    ElMessage.success("连接器连通性测试成功: " + JSON.stringify(res));
  } catch (err: any) {
    ElMessage.error("连接测试失败: " + (err.message || "未知错误"));
  }
}

async function handleToggleConnector(id: number) {
  try {
    const res = await clinicalApi.toggleConnector(id);
    const idx = connectors.value.findIndex((c) => c.id === id);
    if (idx !== -1) {
      connectors.value[idx] = res;
    }
    ElMessage.success(`连接器 [${res.name}] 已${res.enabled ? "启用" : "停用"}`);
  } catch (err: any) {
    ElMessage.error("切换连接器状态失败: " + (err.message || "未知错误"));
  }
}

async function handleSyncConnector(id: number) {
  try {
    const batch = await clinicalApi.syncConnector(id);
    ElMessage.success(`增量抽取成功完成，批次号: ${batch.batchNo}`);
    await refreshAll();
  } catch (err: any) {
    ElMessage.error("执行增量抽取失败: " + (err.message || "未知错误"));
  }
}

async function handleCreateConnector() {
  if (!connectorForm.name || !connectorForm.endpointOrPath) {
    ElMessage.warning("请完整填写连接器名称及端点路径");
    return;
  }
  try {
    const res = await clinicalApi.createConnector({ ...connectorForm });
    connectors.value.push(res);
    showCreateConnectorDialog.value = false;
    resetConnectorForm();
    ElMessage.success(`连接器 [${res.name}] 创建成功`);
  } catch (err: any) {
    ElMessage.error("创建连接器失败: " + (err.message || "未知错误"));
  }
}

function handleFileChange(uploadFileObj: any) {
  if (uploadFileObj.raw) {
    uploadFile.value = uploadFileObj.raw;
  }
}

async function handleImportBatch() {
  if (!uploadFile.value) {
    ElMessage.warning("请选择要上传的多模态病历文件");
    return;
  }
  uploadLoading.value = true;
  importResult.value = null;
  try {
    const formData = new FormData();
    formData.append("file", uploadFile.value);
    formData.append("disease_code", uploadDiseaseCode.value);
    if (uploadPatientId.value !== "") {
      formData.append("patient_id", String(uploadPatientId.value));
    }

    const res = await aiApi.importBatch(formData);
    importResult.value = res;
    ElMessage.success(`批量解析入库完成: 批次 ${res.batch_no}`);
    await refreshAll();
  } catch (err: any) {
    ElMessage.error("批量文书解析入库失败: " + (err.message || "未知错误"));
  } finally {
    uploadLoading.value = false;
  }
}

// Methods: AI Governance Workbench
function handleLoadSample() {
  govDiseaseCode.value = "T2DM";
  rawText.value =
    "患者张某，男，58岁。主诉：口干多饮伴消瘦1月余。既往高血压病史3年，自服氨氯地平5mg QD。查体：BP 138/85 mmHg，BMI 26.2。空腹静脉血糖9.8 mmol/L，HbA1c 8.2%，尿常规微量白蛋白正常。临床诊断：1. 2型糖尿病 (E11.9) 2. 原发性高血压 (I10)。医嘱：盐酸二甲双胍片（格华止）0.5g tid po，继续口服氨氯地平。建议控制饮食，适度有氧运动，每周监测空腹及餐后2小时血糖。";
  ElMessage.info("已载入 2型糖尿病/高血压 综合病历临床样本");
}

async function handleExtractPreview() {
  if (!rawText.value.trim()) {
    ElMessage.warning("请输入或载入待清洗抽取的临床病历文本");
    return;
  }
  previewLoading.value = true;
  commitResult.value = null;
  try {
    const res = await aiApi.extractPreview({
      raw_text: rawText.value,
      disease_code: govDiseaseCode.value,
      patient_id: govPatientId.value !== "" ? Number(govPatientId.value) : undefined,
    });
    previewResult.value = res;
    ElMessage.success(`全维实体抽取完成 (置信度: ${res.confidence.toFixed(2)})`);
  } catch (err: any) {
    ElMessage.error("执行 AI 抽取预演失败: " + (err.message || "未知错误"));
  } finally {
    previewLoading.value = false;
  }
}

async function handleCommit(force: boolean) {
  if (!previewResult.value) {
    ElMessage.warning("请先执行 AI 全维抽取预演");
    return;
  }
  commitLoading.value = true;
  try {
    const res = await aiApi.commitExtracted({
      disease_code: govDiseaseCode.value,
      patient_id: govPatientId.value !== "" ? Number(govPatientId.value) : undefined,
      raw_text: rawText.value,
      bundle: previewResult.value.bundle,
      force_commit: force,
    });
    commitResult.value = res;
    ElMessage.success(
      force ? "已强制提交落库完成" : `按置信度门禁提交完成 (${res.route})`
    );
    await refreshAll();
  } catch (err: any) {
    ElMessage.error("提交落库失败: " + (err.message || "未知错误"));
  } finally {
    commitLoading.value = false;
  }
}

// Methods: Synthetic Data Factory
async function handleGenerateFactory() {
  factoryLoading.value = true;
  factoryResult.value = null;
  try {
    const res = await clinicalApi.generateSyntheticData({
      patientCount: factoryForm.patientCount,
      days: factoryForm.days,
      diseaseMix: factoryForm.diseaseMix,
      includeUnstructuredNotes: factoryForm.includeUnstructuredNotes,
    });
    factoryResult.value = res;
    ElMessage.success(`全维仿真队列生成成功! 批次: ${res.batchNo}`);
    await refreshAll();
  } catch (err: any) {
    ElMessage.error("仿真数据工厂生成失败: " + (err.message || "未知错误"));
  } finally {
    factoryLoading.value = false;
  }
}

onMounted(() => {
  refreshAll();
});
</script>

<template>
  <div class="data-center-view">
    <!-- Header -->
    <div class="dc-header">
      <div class="header-titles">
        <h2 class="main-title">医疗 AI 数据中心 (Clinical Data Center Console)</h2>
        <span class="sub-title">全域临床多模态接入、数据质量完整度大盘、AI治理与全维仿真数据引擎</span>
      </div>
      <div class="header-actions">
        <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新大盘</el-button>
      </div>
    </div>

    <!-- Main Navigation Tabs -->
    <el-tabs v-model="activeTab" class="dc-main-tabs" type="border-card">
      <!-- Tab 1: 数据全景与质量大盘 -->
      <el-tab-pane label="数据全景与质量大盘" name="overview" data-testid="tab-overview">
        <!-- KPI Summary Cards -->
        <div class="kpi-grid">
          <el-card shadow="never" class="kpi-card" data-testid="kpi-patients">
            <div class="kpi-header">总纳管患者数</div>
            <div class="kpi-val">{{ overview.totalPatients }}</div>
            <div class="kpi-foot">全域主索引 (EMPI)</div>
          </el-card>

          <el-card shadow="never" class="kpi-card" data-testid="kpi-encounters">
            <div class="kpi-header">总就诊人次</div>
            <div class="kpi-val">{{ overview.totalEncounters }}</div>
            <div class="kpi-foot">门诊/急诊/住院</div>
          </el-card>

          <el-card shadow="never" class="kpi-card" data-testid="kpi-diagnoses">
            <div class="kpi-header">诊断记录数</div>
            <div class="kpi-val">{{ overview.totalDiagnoses }}</div>
            <div class="kpi-foot">ICD-10 标准化</div>
          </el-card>

          <el-card shadow="never" class="kpi-card" data-testid="kpi-medications">
            <div class="kpi-header">用药医嘱数</div>
            <div class="kpi-val">{{ overview.totalMedications }}</div>
            <div class="kpi-foot">通用名归一映射</div>
          </el-card>

          <el-card shadow="never" class="kpi-card" data-testid="kpi-reports">
            <div class="kpi-header">检验检查报告</div>
            <div class="kpi-val">{{ overview.totalReports }}</div>
            <div class="kpi-foot">LIS / PACS 互联</div>
          </el-card>

          <el-card shadow="never" class="kpi-card" data-testid="kpi-documents">
            <div class="kpi-header">临床文书数</div>
            <div class="kpi-val">{{ overview.totalDocuments }}</div>
            <div class="kpi-foot">病程录 / 门诊病历</div>
          </el-card>

          <el-card shadow="never" class="kpi-card highlight-card" data-testid="kpi-quality-score">
            <div class="kpi-header">平均数据质量评分</div>
            <div class="kpi-val text-primary">{{ overview.averageQualityScore.toFixed(1) }}</div>
            <div class="kpi-foot">
              <el-progress
                :percentage="Math.min(100, Math.round(overview.averageQualityScore))"
                :status="overview.averageQualityScore >= 80 ? 'success' : overview.averageQualityScore >= 60 ? 'warning' : 'exception'"
                :stroke-width="6"
                :show-text="false"
              />
            </div>
          </el-card>
        </div>

        <!-- Missing Domain Breakdown Banner -->
        <el-card shadow="never" class="missing-summary-card" data-testid="missing-domains-summary">
          <div class="missing-summary-header">
            <span class="sec-title">临床数据维度缺失统计 (Missing Clinical Domains)</span>
            <el-tag size="small" type="info">6维度雷达评分考核</el-tag>
          </div>
          <div class="missing-tags-row">
            <span v-if="!overview.missingDomainCounts || Object.keys(overview.missingDomainCounts).length === 0" class="text-muted">
              全院数据完整度优良，暂无显著缺失维度统计。
            </span>
            <el-tag
              v-for="(count, domain) in overview.missingDomainCounts"
              :key="domain"
              type="danger"
              effect="plain"
              class="domain-count-tag"
            >
              {{ domain }}: 缺失 {{ count }} 人
            </el-tag>
          </div>
        </el-card>

        <!-- Patient Quality Table -->
        <el-card shadow="never" class="quality-table-card">
          <template #header>
            <div class="table-header-row">
              <span class="sec-title">患者临床数据质量明细台账 ({{ filteredQualityList.length }})</span>
              <div class="table-filters">
                <el-input
                  v-model="qualityMinScore"
                  type="number"
                  placeholder="最低得分筛选"
                  size="small"
                  style="width: 130px;"
                />
                <el-input
                  v-model="qualityFilterDomain"
                  placeholder="筛选缺失域 (如 ENCOUNTER)"
                  size="small"
                  style="width: 200px;"
                />
              </div>
            </div>
          </template>

          <el-table
            :data="filteredQualityList"
            stripe
            size="small"
            style="width: 100%"
            data-testid="quality-table"
          >
            <el-table-column prop="patientId" label="患者ID" width="80" />
            <el-table-column prop="patientPseudoId" label="伪匿名编号" width="130" />
            <el-table-column prop="score" label="综合得分" width="160">
              <template #default="{ row }">
                <div class="progress-cell">
                  <span class="score-text">{{ row.score.toFixed(1) }}</span>
                  <el-progress
                    :percentage="Math.min(100, Math.round(row.score))"
                    :status="row.score >= 80 ? 'success' : row.score >= 60 ? 'warning' : 'exception'"
                    :stroke-width="6"
                    style="flex: 1;"
                    :show-text="false"
                  />
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="baselineScore" label="基线分" width="75" />
            <el-table-column prop="encounterScore" label="就诊分" width="75" />
            <el-table-column prop="diagnosisScore" label="诊断分" width="75" />
            <el-table-column prop="medicationScore" label="用药分" width="75" />
            <el-table-column prop="reportScore" label="报告分" width="75" />
            <el-table-column prop="metricScore" label="指标分" width="75" />
            <el-table-column prop="missingDomains" label="缺失临床域">
              <template #default="{ row }">
                <div class="tags-wrap">
                  <el-tag
                    v-for="domain in row.missingDomains"
                    :key="domain"
                    size="small"
                    type="danger"
                    effect="plain"
                  >
                    {{ domain }}
                  </el-tag>
                  <span v-if="!row.missingDomains || row.missingDomains.length === 0" class="text-success text-xs">
                    完整
                  </span>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="evaluatedAt" label="评估时间" width="160" />
            <el-table-column label="操作" width="110" fixed="right">
              <template #default="{ row }">
                <el-button
                  type="primary"
                  link
                  size="small"
                  :data-testid="'view-patient-' + row.patientId"
                  @click="navigateToPatient(row.patientId)"
                >
                  查看360档案
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <!-- Tab 2: 多源接入与定时抽取 -->
      <el-tab-pane label="多源接入与定时抽取" name="connectors" data-testid="tab-connectors">
        <!-- Connectors list card -->
        <el-card shadow="never" class="connectors-card">
          <template #header>
            <div class="table-header-row">
              <span class="sec-title">临床数据源连接器 (HIS / LIS / FHIR)</span>
              <el-button
                type="primary"
                size="small"
                :icon="Plus"
                data-testid="btn-create-connector"
                @click="openCreateConnectorDialog"
              >
                新建连接器
              </el-button>
            </div>
          </template>

          <el-table
            :data="connectors"
            stripe
            size="small"
            style="width: 100%"
            data-testid="connectors-table"
          >
            <el-table-column prop="name" label="连接器名称" width="180" />
            <el-table-column prop="sourceType" label="类型" width="120">
              <template #default="{ row }">
                <el-tag size="small" effect="plain">{{ row.sourceType }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="endpointOrPath" label="端点地址/数据库URL" />
            <el-table-column label="增量水位" width="150">
              <template #default="{ row }">
                <span class="text-xs">{{ row.watermarkColumn }}: {{ row.watermarkValue || "未设" }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="lastSyncAt" label="上次同步" width="160">
              <template #default="{ row }">{{ row.lastSyncAt || "从未同步" }}</template>
            </el-table-column>
            <el-table-column prop="totalIngested" label="累计抽取" width="90" />
            <el-table-column prop="status" label="状态" width="90">
              <template #default="{ row }">
                <el-tag size="small" :type="connectorStatusTagType(row.status)">
                  {{ row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="启用" width="80">
              <template #default="{ row }">
                <el-switch
                  :model-value="row.enabled"
                  size="small"
                  :data-testid="'toggle-connector-' + row.id"
                  @change="handleToggleConnector(row.id)"
                />
              </template>
            </el-table-column>
            <el-table-column label="操作" width="190" fixed="right">
              <template #default="{ row }">
                <el-button
                  type="primary"
                  link
                  size="small"
                  :data-testid="'test-connector-' + row.id"
                  @click="handleTestConnector(row.id)"
                >
                  测试连通
                </el-button>
                <el-button
                  type="success"
                  link
                  size="small"
                  :data-testid="'sync-connector-' + row.id"
                  @click="handleSyncConnector(row.id)"
                >
                  立即增量抽取
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>

        <!-- Multimodal Batch File Importer Card -->
        <el-card shadow="never" class="batch-upload-card">
          <template #header>
            <div class="table-header-row">
              <span class="sec-title">多模态批量文书导入 (CSV / JSON / PDF / TXT)</span>
              <el-tag size="small" type="primary">AI 实体抽取流水线</el-tag>
            </div>
          </template>

          <div class="upload-form-row">
            <el-form :inline="true" size="small">
              <el-form-item label="所属专病病种">
                <el-select
                  v-model="uploadDiseaseCode"
                  data-testid="select-import-disease"
                  style="width: 140px;"
                >
                  <el-option label="2型糖尿病 (T2DM)" value="T2DM" />
                  <el-option label="原发性高血压 (HTN)" value="HTN" />
                  <el-option label="慢性肾病 (CKD)" value="CKD" />
                </el-select>
              </el-form-item>

              <el-form-item label="指定患者ID (可选)">
                <el-input
                  v-model="uploadPatientId"
                  placeholder="留空则按文件识别"
                  data-testid="input-import-patient"
                  style="width: 150px;"
                />
              </el-form-item>

              <el-form-item>
                <el-upload
                  action="#"
                  :auto-upload="false"
                  :show-file-list="true"
                  accept=".csv,.json,.pdf,.txt"
                  :on-change="handleFileChange"
                  data-testid="upload-batch"
                >
                  <el-button size="small" :icon="UploadFilled">选取病历/报告文件</el-button>
                </el-upload>
              </el-form-item>

              <el-form-item>
                <el-button
                  type="primary"
                  size="small"
                  :loading="uploadLoading"
                  data-testid="btn-import-batch"
                  @click="handleImportBatch"
                >
                  上传并执行实体抽取
                </el-button>
              </el-form-item>
            </el-form>
          </div>

          <div v-if="importResult" class="import-result-box" data-testid="import-result">
            <el-alert
              :title="`文件解析批次 [${importResult.batch_no}] 入库完成`"
              type="success"
              show-icon
              :closable="false"
            >
              <div class="import-stats-summary">
                <span>总计记录: {{ importResult.total_records }}</span>
                <span class="text-success">自动入库: {{ importResult.auto_committed }}</span>
                <span class="text-warning">需人工复核: {{ importResult.flagged_review }}</span>
                <span class="text-danger">失败记录: {{ importResult.failed_records }}</span>
              </div>
            </el-alert>
          </div>
        </el-card>

        <!-- Batch Ledger Table -->
        <el-card shadow="never" class="batches-card">
          <template #header>
            <span class="sec-title">数据接入批次台账 (Ingestion Batches)</span>
          </template>

          <el-table
            :data="batches"
            stripe
            size="small"
            style="width: 100%"
            data-testid="batches-table"
          >
            <el-table-column prop="batchNo" label="批次编号" width="180" />
            <el-table-column prop="sourceFormat" label="数据源格式" width="120">
              <template #default="{ row }">
                <el-tag size="small" type="info">{{ row.sourceFormat }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="totalRecords" label="总记录数" width="90" />
            <el-table-column prop="autoCommitted" label="自动入库" width="90" />
            <el-table-column prop="flaggedReview" label="待复核" width="90" />
            <el-table-column prop="failedRecords" label="失败数" width="80" />
            <el-table-column prop="qualityScore" label="质量评分" width="90">
              <template #default="{ row }">{{ row.qualityScore ? row.qualityScore.toFixed(1) : "-" }}</template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="100">
              <template #default="{ row }">
                <el-tag
                  size="small"
                  :type="row.status === 'COMPLETED' ? 'success' : row.status === 'FAILED' ? 'danger' : 'warning'"
                >
                  {{ row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="createdAt" label="开始时间" width="160" />
            <el-table-column prop="finishedAt" label="完成时间" width="160" />
          </el-table>
        </el-card>
      </el-tab-pane>

      <!-- Tab 3: AI 病历洗数与治理工作台 -->
      <el-tab-pane label="AI 病历洗数与治理工作台" name="governance" data-testid="tab-governance">
        <div class="split-pane-layout">
          <!-- Left: Input & Trigger -->
          <div class="gov-left-pane" data-testid="governance-left">
            <el-card shadow="never" class="gov-card">
              <template #header>
                <div class="table-header-row">
                  <span class="sec-title">非结构化临床病历输入</span>
                  <el-button
                    size="small"
                    type="primary"
                    link
                    data-testid="btn-load-sample"
                    @click="handleLoadSample"
                  >
                    载入真实病历样本
                  </el-button>
                </div>
              </template>

              <el-form label-position="top" size="small">
                <el-form-item label="对应专病病种">
                  <el-select
                    v-model="govDiseaseCode"
                    data-testid="select-gov-disease"
                    style="width: 100%;"
                  >
                    <el-option label="2型糖尿病 (T2DM)" value="T2DM" />
                    <el-option label="原发性高血压 (HTN)" value="HTN" />
                    <el-option label="慢性肾病 (CKD)" value="CKD" />
                  </el-select>
                </el-form-item>

                <el-form-item label="患者ID (可选，留空由后台自动建档或归属)">
                  <el-input
                    v-model="govPatientId"
                    placeholder="输入患者主键 ID (如 1)"
                    data-testid="input-gov-patient-id"
                  />
                </el-form-item>

                <el-form-item label="非结构化文本内容 (门诊病历 / 出院小结 / 医嘱文本)">
                  <el-input
                    v-model="rawText"
                    type="textarea"
                    :rows="9"
                    placeholder="粘贴临床自然语言病历文书..."
                    data-testid="input-gov-raw-text"
                  />
                </el-form-item>

                <div class="gov-action-btns">
                  <el-button
                    type="primary"
                    :icon="Cpu"
                    :loading="previewLoading"
                    data-testid="btn-extract-preview"
                    @click="handleExtractPreview"
                  >
                    AI 全维抽取预演 (Extract Preview)
                  </el-button>
                </div>
              </el-form>
            </el-card>
          </div>

          <!-- Right: Structured Preview & Commit Actions -->
          <div class="gov-right-pane" data-testid="governance-right">
            <el-card shadow="never" class="gov-card">
              <template #header>
                <div class="table-header-row">
                  <span class="sec-title">抽取结果预演与置信度门禁</span>
                  <div v-if="previewResult" class="preview-badges">
                    <el-tag
                      type="info"
                      effect="dark"
                      data-testid="preview-confidence"
                    >
                      置信度: {{ previewResult.confidence.toFixed(2) }}
                    </el-tag>
                    <el-tag
                      :type="previewResult.route_preview === 'AUTO_COMMIT' ? 'success' : 'warning'"
                      effect="dark"
                      data-testid="preview-route"
                    >
                      路由预演: {{ previewResult.route_preview }}
                    </el-tag>
                  </div>
                </div>
              </template>

              <div v-if="!previewResult" class="empty-preview-placeholder">
                <el-icon :size="48" color="#94a3b8"><DataLine /></el-icon>
                <span>请在左侧输入病历文本并点击「AI 全维抽取预演」</span>
              </div>

              <div v-else class="preview-content">
                <!-- Encounter Preview -->
                <div class="preview-section" data-testid="preview-encounter">
                  <div class="section-badge">就诊记录 (Encounter)</div>
                  <div v-if="previewResult.bundle.encounter" class="preview-details">
                    <span><strong>科室:</strong> {{ previewResult.bundle.encounter.department }}</span>
                    <span><strong>主治:</strong> {{ previewResult.bundle.encounter.attending_doctor }}</span>
                    <span><strong>类型:</strong> {{ previewResult.bundle.encounter.encounter_type }}</span>
                    <span><strong>主诉:</strong> {{ previewResult.bundle.encounter.chief_complaint }}</span>
                  </div>
                  <div v-else class="text-muted text-xs">未识别到就诊记录</div>
                </div>

                <!-- Diagnoses Preview -->
                <div class="preview-section" data-testid="preview-diagnoses">
                  <div class="section-badge">ICD-10 诊断 (Diagnoses)</div>
                  <div class="preview-tags-row">
                    <el-tag
                      v-for="(diag, idx) in previewResult.bundle.diagnoses || []"
                      :key="idx"
                      size="small"
                      type="primary"
                    >
                      {{ diag.icd10_code }} - {{ diag.disease_name }} ({{ diag.diagnosis_type }})
                    </el-tag>
                  </div>
                </div>

                <!-- Medications Preview -->
                <div class="preview-section" data-testid="preview-medications">
                  <div class="section-badge">归一化用药医嘱 (Medications)</div>
                  <div class="preview-tags-row">
                    <el-tag
                      v-for="(med, idx) in previewResult.bundle.medications || []"
                      :key="idx"
                      size="small"
                      type="success"
                    >
                      {{ med.drug_name }} -> [{{ med.generic_name }}] {{ med.dosage }} {{ med.frequency }}
                    </el-tag>
                  </div>
                </div>

                <!-- Reports Preview -->
                <div class="preview-section" data-testid="preview-reports">
                  <div class="section-badge">检验检查报告 (Reports)</div>
                  <div class="preview-tags-row">
                    <el-tag
                      v-for="(rep, idx) in previewResult.bundle.lab_reports || []"
                      :key="idx"
                      size="small"
                      :type="rep.abnormal_flag ? 'danger' : 'info'"
                    >
                      {{ rep.report_name }} ({{ rep.abnormal_flag ? "异常" : "正常" }})
                    </el-tag>
                  </div>
                </div>

                <!-- Metrics Preview -->
                <div class="preview-section" data-testid="preview-metrics">
                  <div class="section-badge">提取监测指标 (Metrics)</div>
                  <div class="preview-tags-row">
                    <el-tag
                      v-for="(m, idx) in previewResult.bundle.metrics || []"
                      :key="idx"
                      size="small"
                      type="warning"
                    >
                      {{ m.metric_code }}: {{ m.value_num }} {{ m.unit }}
                    </el-tag>
                  </div>
                </div>

                <!-- Documents Preview -->
                <div class="preview-section" data-testid="preview-documents">
                  <div class="section-badge">临床文书 (Documents)</div>
                  <div class="preview-tags-row">
                    <el-tag
                      v-for="(doc, idx) in previewResult.bundle.clinical_documents || []"
                      :key="idx"
                      size="small"
                      type="info"
                    >
                      [{{ doc.doc_type }}] {{ doc.title }}
                    </el-tag>
                  </div>
                </div>

                <!-- Commit Action Buttons -->
                <div class="commit-actions-row">
                  <el-button
                    type="success"
                    :loading="commitLoading"
                    data-testid="btn-auto-commit"
                    @click="handleCommit(false)"
                  >
                    按门禁自动提交 (Commit with Gate)
                  </el-button>
                  <el-button
                    type="danger"
                    plain
                    :loading="commitLoading"
                    data-testid="btn-force-commit"
                    @click="handleCommit(true)"
                  >
                    强制提交落库 (Force Commit)
                  </el-button>
                </div>

                <div v-if="commitResult" class="commit-result-box" data-testid="commit-result">
                  <el-alert
                    :title="`提交执行完成: 路由判定 [${commitResult.route}]`"
                    :type="commitResult.route === 'AUTO_COMMITTED' ? 'success' : 'warning'"
                    show-icon
                    :closable="false"
                  >
                    <span class="text-xs">
                      置信度 {{ commitResult.confidence.toFixed(2) }}，入库结果:
                      {{ JSON.stringify(commitResult.result) }}
                    </span>
                  </el-alert>
                </div>
              </div>
            </el-card>
          </div>
        </div>
      </el-tab-pane>

      <!-- Tab 4: 全维仿真病例数据工厂 -->
      <el-tab-pane label="全维仿真病例数据工厂" name="factory" data-testid="tab-factory">
        <el-card shadow="never" class="factory-card">
          <template #header>
            <div class="table-header-row">
              <span class="sec-title">全维真实感临床仿真数据生成引擎</span>
              <el-tag size="small" type="success">支持跨就诊/诊断/用药/检查/文书一体化合成</el-tag>
            </div>
          </template>

          <el-form label-width="180px" style="max-width: 650px;" data-testid="factory-form">
            <el-form-item label="生成仿真患者规模">
              <el-input-number
                v-model="factoryForm.patientCount"
                :min="1"
                :max="500"
                data-testid="input-factory-count"
              />
              <span class="form-hint">个仿真患者个体</span>
            </el-form-item>

            <el-form-item label="病种混合权重">
              <el-input
                v-model="factoryForm.diseaseMix"
                placeholder="如 T2DM:0.4,HTN:0.4,CKD:0.2"
                data-testid="input-factory-mix"
              />
              <span class="form-hint">指定各病种人群占比比例</span>
            </el-form-item>

            <el-form-item label="历史随访跨度 (天)">
              <el-input-number
                v-model="factoryForm.days"
                :min="7"
                :max="365"
                data-testid="input-factory-days"
              />
              <span class="form-hint">时间序列指标与就诊跨度</span>
            </el-form-item>

            <el-form-item label="包含非结构化病程文书">
              <el-switch
                v-model="factoryForm.includeUnstructuredNotes"
                data-testid="switch-factory-notes"
              />
              <span class="form-hint">同时生成对应自然语言门诊病历文书</span>
            </el-form-item>

            <el-form-item>
              <el-button
                type="primary"
                size="large"
                :icon="MagicStick"
                :loading="factoryLoading"
                data-testid="btn-generate-factory"
                @click="handleGenerateFactory"
              >
                一键生成全维仿真患者 (Generate Synthetic Patients)
              </el-button>
            </el-form-item>
          </el-form>

          <!-- Generation Stats Card -->
          <div v-if="factoryResult" class="factory-result-box" data-testid="factory-result">
            <el-card shadow="never" class="result-inner-card">
              <template #header>
                <div class="table-header-row">
                  <span class="sec-title text-success">
                    仿真数据集批量生成完成 (批次: {{ factoryResult.batchNo }})
                  </span>
                  <el-tag type="success" effect="dark">
                    平均质量评分: {{ factoryResult.averageQualityScore.toFixed(1) }}
                  </el-tag>
                </div>
              </template>

              <div class="result-stats-grid">
                <div class="res-stat-item">
                  <span class="res-label">生成患者数:</span>
                  <span class="res-num">{{ factoryResult.patientsCreated }}</span>
                </div>
                <div class="res-stat-item">
                  <span class="res-label">就诊记录数:</span>
                  <span class="res-num">{{ factoryResult.encountersCreated }}</span>
                </div>
                <div class="res-stat-item">
                  <span class="res-label">ICD-10诊断:</span>
                  <span class="res-num">{{ factoryResult.diagnosesCreated }}</span>
                </div>
                <div class="res-stat-item">
                  <span class="res-label">用药医嘱数:</span>
                  <span class="res-num">{{ factoryResult.medicationsCreated }}</span>
                </div>
                <div class="res-stat-item">
                  <span class="res-label">检验检查报告:</span>
                  <span class="res-num">{{ factoryResult.reportsCreated }}</span>
                </div>
                <div class="res-stat-item">
                  <span class="res-label">临床病程文书:</span>
                  <span class="res-num">{{ factoryResult.documentsCreated }}</span>
                </div>
                <div class="res-stat-item">
                  <span class="res-label">时间序列指标:</span>
                  <span class="res-num">{{ factoryResult.metricsCreated }}</span>
                </div>
              </div>
            </el-card>
          </div>
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <!-- Create Connector Dialog -->
    <el-dialog
      v-model="showCreateConnectorDialog"
      title="新建临床数据源连接器"
      width="540px"
      data-testid="dialog-create-connector"
    >
      <el-form label-position="top" size="small">
        <el-form-item label="连接器名称" required>
          <el-input
            v-model="connectorForm.name"
            placeholder="例如: 医院HIS门诊就诊库"
            data-testid="input-connector-name"
          />
        </el-form-item>

        <el-form-item label="源类型 (Source Type)" required>
          <el-select
            v-model="connectorForm.sourceType"
            data-testid="select-connector-type"
            style="width: 100%;"
          >
            <el-option label="HIS 数据库视图 (HIS_DB_VIEW)" value="HIS_DB_VIEW" />
            <el-option label="LIS 检验系统接口 (LIS_API)" value="LIS_API" />
            <el-option label="HL7 FHIR R4 标准服务 (FHIR_R4)" value="FHIR_R4" />
          </el-select>
        </el-form-item>

        <el-form-item label="端点地址或 JDBC URL" required>
          <el-input
            v-model="connectorForm.endpointOrPath"
            placeholder="例如: jdbc:postgresql://... 或 https://api..."
            data-testid="input-connector-endpoint"
          />
        </el-form-item>

        <el-form-item label="定时同步 Cron 表达式">
          <el-input
            v-model="connectorForm.cronExpr"
            placeholder="例如: 0 0 * * * ?"
            data-testid="input-connector-cron"
          />
        </el-form-item>

        <div style="display: flex; gap: 12px;">
          <el-form-item label="增量水位列名" style="flex: 1;">
            <el-input
              v-model="connectorForm.watermarkColumn"
              placeholder="例如: updated_at"
              data-testid="input-connector-watermark-col"
            />
          </el-form-item>
          <el-form-item label="初始水位值" style="flex: 1;">
            <el-input
              v-model="connectorForm.watermarkValue"
              placeholder="例如: 2026-01-01 00:00:00"
              data-testid="input-connector-watermark-val"
            />
          </el-form-item>
        </div>

        <el-form-item label="高级参数配置 (JSON)">
          <el-input
            v-model="connectorForm.configJson"
            type="textarea"
            :rows="3"
            placeholder="{}"
            data-testid="input-connector-config"
          />
        </el-form-item>

        <el-form-item label="立即启用连接器">
          <el-switch
            v-model="connectorForm.enabled"
            data-testid="switch-connector-enabled"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="showCreateConnectorDialog = false">取消</el-button>
        <el-button
          type="primary"
          data-testid="btn-submit-connector"
          @click="handleCreateConnector"
        >
          确定创建
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.data-center-view {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.dc-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.main-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--text);
  margin: 0;
}

.sub-title {
  font-size: 13px;
  color: var(--text-muted);
}

.dc-main-tabs {
  border-radius: var(--radius-md);
  background: var(--surface);
}

/* KPI Grid */
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
  gap: 14px;
  margin-bottom: 20px;
}

.kpi-card {
  border-radius: var(--radius-sm);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.highlight-card {
  border-left: 3px solid var(--primary);
}

.kpi-header {
  font-size: 13px;
  color: var(--text-muted);
}

.kpi-val {
  font-size: 24px;
  font-weight: 700;
  color: var(--text);
}

.kpi-foot {
  font-size: 11px;
  color: var(--text-muted);
  margin-top: 4px;
}

.missing-summary-card {
  margin-bottom: 20px;
  border-radius: var(--radius-sm);
}

.missing-summary-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.sec-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text);
}

.missing-tags-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.domain-count-tag {
  font-size: 12px;
}

.quality-table-card,
.connectors-card,
.batch-upload-card,
.batches-card,
.factory-card,
.gov-card {
  border-radius: var(--radius-sm);
  margin-bottom: 20px;
}

.table-header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.table-filters {
  display: flex;
  gap: 8px;
}

.progress-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.score-text {
  font-weight: 600;
  width: 32px;
}

.tags-wrap {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.upload-form-row {
  margin-bottom: 12px;
}

.import-result-box {
  margin-top: 12px;
}

.import-stats-summary {
  display: flex;
  gap: 16px;
  font-size: 13px;
  margin-top: 6px;
}

/* Split Pane */
.split-pane-layout {
  display: grid;
  grid-template-columns: 1fr 1.2fr;
  gap: 20px;
}

@media (max-width: 1024px) {
  .split-pane-layout {
    grid-template-columns: 1fr;
  }
}

.gov-action-btns {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

.preview-badges {
  display: flex;
  gap: 8px;
}

.empty-preview-placeholder {
  min-height: 280px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: var(--text-muted);
  font-size: 13px;
}

.preview-content {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.preview-section {
  background: #f8fafc;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.section-badge {
  font-size: 12px;
  font-weight: 600;
  color: var(--primary);
}

.preview-details {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 13px;
}

.preview-tags-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.commit-actions-row {
  display: flex;
  gap: 12px;
  justify-content: flex-end;
  margin-top: 8px;
}

.commit-result-box {
  margin-top: 10px;
}

.form-hint {
  font-size: 12px;
  color: var(--text-muted);
  margin-left: 12px;
}

.factory-result-box {
  margin-top: 24px;
}

.result-inner-card {
  background: #f0fdf4;
  border-color: #bbf7d0;
}

.result-stats-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(130px, 1fr));
  gap: 12px;
  margin-top: 12px;
}

.res-stat-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.res-label {
  font-size: 12px;
  color: var(--text-muted);
}

.res-num {
  font-size: 18px;
  font-weight: 700;
  color: var(--text);
}

.text-muted {
  color: var(--text-muted);
}

.text-xs {
  font-size: 11px;
}

.text-success {
  color: var(--success);
}

.text-warning {
  color: var(--warning);
}

.text-danger {
  color: var(--danger);
}

.text-primary {
  color: var(--primary);
}
</style>
