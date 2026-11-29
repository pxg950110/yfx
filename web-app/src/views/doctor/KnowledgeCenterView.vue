<script setup lang="ts">
import { ref, onMounted } from "vue";
import { ElMessage, type UploadInstance, type UploadFile } from "element-plus";
import { Refresh, Upload, Link, Connection, DocumentChecked, Warning } from "@element-plus/icons-vue";
import {
  aiApi,
  type PendingCurationItem,
  type KnowledgeConflictItem,
  type UrlImportRequest,
  type SubscriptionCreateRequest,
} from "@/api/ai";

const loading = ref(false);
const errorMessage = ref("");

// Active Tab
const activeTab = ref("curation");

// 1. Pending Curation
const pendingCuration = ref<PendingCurationItem[]>([]);

// 2. Knowledge Conflicts
const conflicts = ref<KnowledgeConflictItem[]>([]);

// 3. Document Upload Form
const uploadForm = ref({
  title: "",
  disease_code: "T2DM",
  authority_tier: 2,
  audience_scope: "DOCTOR_ONLY",
});
const selectedFile = ref<File | null>(null);
const uploading = ref(false);
const uploadRef = ref<UploadInstance>();

// 4. URL Import Form
const urlImportForm = ref<UrlImportRequest>({
  url: "",
  disease_code: "T2DM",
  authority_tier: 2,
  audience_scope: "DOCTOR_ONLY",
});
const importingUrl = ref(false);

// 5. Subscription & Sync
const subscriptionForm = ref<SubscriptionCreateRequest>({
  disease_code: "T2DM",
  connector_type: "PUBMED",
  query_or_url: "",
  cron_expr: "0 0 * * *",
  max_items: 20,
});
const creatingSub = ref(false);
const syncSubId = ref<string>("");
const syncing = ref(false);
const syncResult = ref<string>("");

async function loadData() {
  loading.value = true;
  errorMessage.value = "";
  try {
    const [curationData, conflictsData] = await Promise.all([
      aiApi.listPendingCuration(),
      aiApi.listConflicts(),
    ]);
    pendingCuration.value = curationData || [];
    conflicts.value = conflictsData || [];
  } catch (err: any) {
    errorMessage.value = err.message || "加载知识库策展与冲突数据失败";
    ElMessage.error(errorMessage.value);
  } finally {
    loading.value = false;
  }
}

async function handleApproveCuration(item: PendingCurationItem) {
  try {
    await aiApi.approveCuration(item.id);
    pendingCuration.value = pendingCuration.value.filter((doc) => doc.id !== item.id);
    ElMessage.success(`知识文献 #${item.id} 审核通过并已激活`);
  } catch (err: any) {
    ElMessage.error("审核通过失败: " + (err.message || "未知错误"));
  }
}

async function handleResolveConflict(
  conflict: KnowledgeConflictItem,
  action: "CONFIRM_SUPERSEDE" | "DISMISS"
) {
  if (action === "CONFIRM_SUPERSEDE" && conflict.conflict_type !== "SUPERSEDE_CANDIDATE") {
    ElMessage.warning("前沿研究文献 (FRONTIER_ALERT) 仅作参考提示，禁止直接替代权威指南！");
    return;
  }

  try {
    await aiApi.resolveConflict(conflict.id, action);
    conflicts.value = conflicts.value.filter((c) => c.id !== conflict.id);
    if (action === "CONFIRM_SUPERSEDE") {
      ElMessage.success(`冲突 #${conflict.id} 已执行版本替代更新`);
    } else {
      ElMessage.info(`冲突 #${conflict.id} 已忽略处置`);
    }
  } catch (err: any) {
    ElMessage.error("冲突处置失败: " + (err.message || "未知错误"));
  }
}

function handleFileChange(uploadFile: UploadFile) {
  if (uploadFile.raw) {
    selectedFile.value = uploadFile.raw;
  }
}

async function handleUploadKnowledge() {
  if (!selectedFile.value) {
    ElMessage.warning("请选择要上传的文件");
    return;
  }
  uploading.value = true;
  try {
    const formData = new FormData();
    formData.append("file", selectedFile.value);
    formData.append("title", uploadForm.value.title || selectedFile.value.name);
    formData.append("disease_code", uploadForm.value.disease_code);
    formData.append("authority_tier", String(uploadForm.value.authority_tier));
    formData.append("audience_scope", uploadForm.value.audience_scope);

    const res = await aiApi.uploadKnowledge(formData);
    ElMessage.success(`指南上传成功: ${res.title} (ID: ${res.id})`);
    uploadForm.value.title = "";
    selectedFile.value = null;
    uploadRef.value?.clearFiles();
    await loadData();
  } catch (err: any) {
    ElMessage.error("指南上传失败: " + (err.message || "未知错误"));
  } finally {
    uploading.value = false;
  }
}

async function handleImportUrl() {
  if (!urlImportForm.value.url.trim()) {
    ElMessage.warning("请输入有效的文献 URL");
    return;
  }
  importingUrl.value = true;
  try {
    const res = await aiApi.importKnowledgeUrl(urlImportForm.value);
    ElMessage.success(`URL 导入成功: ${res.title || "已进入解析管道"}`);
    urlImportForm.value.url = "";
    await loadData();
  } catch (err: any) {
    ElMessage.error("URL 导入失败: " + (err.message || "未知错误"));
  } finally {
    importingUrl.value = false;
  }
}

async function handleCreateSubscription() {
  if (!subscriptionForm.value.query_or_url.trim()) {
    ElMessage.warning("请输入检索式或数据源 URL");
    return;
  }
  creatingSub.value = true;
  try {
    const res = await aiApi.createSubscription(subscriptionForm.value);
    ElMessage.success(`订阅源创建成功 (ID: ${res.id})`);
    syncSubId.value = String(res.id);
    subscriptionForm.value.query_or_url = "";
  } catch (err: any) {
    ElMessage.error("创建订阅失败: " + (err.message || "未知错误"));
  } finally {
    creatingSub.value = false;
  }
}

async function handleTriggerSync() {
  if (!syncSubId.value.trim()) {
    ElMessage.warning("请输入订阅源 ID");
    return;
  }
  syncing.value = true;
  syncResult.value = "";
  try {
    const res = await aiApi.triggerSync(syncSubId.value.trim());
    syncResult.value = `同步作业 #${res.job_id}: 状态 ${res.status}, 抓取 ${res.fetched} 条, 入库 ${res.ingested} 条`;
    ElMessage.success("知识源同步触发成功");
    await loadData();
  } catch (err: any) {
    ElMessage.error("同步失败: " + (err.message || "未知错误"));
  } finally {
    syncing.value = false;
  }
}

onMounted(() => {
  loadData();
});
</script>

<template>
  <div class="knowledge-center-view">
    <!-- Header -->
    <div class="view-header">
      <div>
        <h2 class="view-title">专病知识库工作台 — 策展与冲突消解</h2>
        <p class="view-subtitle">临床指南上传、订阅同步、待复核文献专家策展与 Tier 1 冲突消解保护</p>
      </div>
      <el-button
        type="default"
        class="refresh-btn"
        :icon="Refresh"
        :loading="loading"
        @click="loadData"
      >
        刷新数据
      </el-button>
    </div>

    <el-alert
      v-if="errorMessage"
      type="error"
      :title="errorMessage"
      show-icon
      :closable="false"
      class="state-alert"
    />

    <el-tabs v-model="activeTab" class="knowledge-tabs" type="border-card">
      <!-- Tab 1: Curation & Conflict Resolution Desk -->
      <el-tab-pane label="专家策展与版本消解" name="curation">
        <div class="curation-grid">
          <!-- Pending Curation Pool -->
          <el-card class="box-card" shadow="never">
            <template #header>
              <div class="card-header">
                <div class="header-left">
                  <el-tag type="warning" effect="dark">待复核 (PENDING)</el-tag>
                  <h3>文献策展待复核池 ({{ pendingCuration.length }})</h3>
                </div>
              </div>
            </template>

            <div v-if="pendingCuration.length === 0" class="empty-state">
              暂无待复核指南文献
            </div>

            <div v-else class="curation-list">
              <div
                v-for="item in pendingCuration"
                :key="item.id"
                class="curation-item"
              >
                <div class="curation-top">
                  <el-tag size="small" type="primary">{{ item.disease_code }}</el-tag>
                  <span class="doc-title">{{ item.title }}</span>
                  <el-tag size="small" type="info" effect="plain">
                    权威层级: Tier {{ item.authority_tier ?? 2 }}
                  </el-tag>
                </div>
                <div class="triage-reason">
                  <span class="reason-label">分流原因:</span>
                  <span class="reason-text">{{ item.triage_reason }}</span>
                </div>
                <div class="curation-actions">
                  <el-button
                    type="success"
                    size="small"
                    :data-testid="`approve-curation-${item.id}`"
                    :icon="DocumentChecked"
                    @click="handleApproveCuration(item)"
                  >
                    审核通过并激活
                  </el-button>
                </div>
              </div>
            </div>
          </el-card>

          <!-- Conflict Resolution Pool -->
          <el-card class="box-card" shadow="never">
            <template #header>
              <div class="card-header">
                <div class="header-left">
                  <el-tag type="danger" effect="dark">版本冲突</el-tag>
                  <h3>指南冲突消解中心 ({{ conflicts.length }})</h3>
                </div>
              </div>
            </template>

            <div v-if="conflicts.length === 0" class="empty-state">
              当前知识库无版本或前沿冲突
            </div>

            <div v-else class="conflict-list">
              <div
                v-for="c in conflicts"
                :key="c.id"
                class="conflict-item"
                :class="{ 'frontier-alert-item': c.conflict_type === 'FRONTIER_ALERT' }"
              >
                <div class="conflict-top">
                  <el-tag
                    :type="c.conflict_type === 'SUPERSEDE_CANDIDATE' ? 'warning' : 'danger'"
                    size="small"
                    effect="dark"
                  >
                    {{ c.conflict_type }}
                  </el-tag>
                  <el-tag size="small" type="info">{{ c.disease_code }}</el-tag>
                  <span class="conflict-docs">
                    新文献 #{{ c.new_document_id }} vs 既有 #{{ c.existing_document_id }}
                  </span>
                </div>

                <p class="conflict-summary">{{ c.summary }}</p>

                <!-- Protection Notice for FRONTIER_ALERT -->
                <el-alert
                  v-if="c.conflict_type === 'FRONTIER_ALERT'"
                  type="info"
                  :closable="false"
                  show-icon
                  class="tier1-protection-note"
                >
                  【Tier 1 保护机制】前沿 RCT / 试验文献仅供提示，不可直接替代权威指南！
                </el-alert>

                <div class="conflict-actions">
                  <el-button
                    type="danger"
                    size="small"
                    :data-testid="`supersede-conflict-${c.id}`"
                    :disabled="c.conflict_type !== 'SUPERSEDE_CANDIDATE'"
                    @click="handleResolveConflict(c, 'CONFIRM_SUPERSEDE')"
                  >
                    确认版本替代 (CONFIRM_SUPERSEDE)
                  </el-button>
                  <el-button
                    type="info"
                    size="small"
                    :data-testid="`dismiss-conflict-${c.id}`"
                    @click="handleResolveConflict(c, 'DISMISS')"
                  >
                    忽略保持 (DISMISS)
                  </el-button>
                </div>
              </div>
            </div>
          </el-card>
        </div>
      </el-tab-pane>

      <!-- Tab 2: Ingestion & Upload -->
      <el-tab-pane label="文献上传与 URL 导入" name="ingest">
        <div class="ingest-grid">
          <!-- File Upload Card -->
          <el-card class="box-card" shadow="never">
            <template #header>
              <div class="card-header">
                <h3>本地文献上传入库</h3>
              </div>
            </template>

            <el-form :model="uploadForm" label-width="110px" class="form-body">
              <el-form-item label="专病编码">
                <el-input v-model="uploadForm.disease_code" placeholder="如 T2DM / HTN" />
              </el-form-item>
              <el-form-item label="文献标题">
                <el-input v-model="uploadForm.title" placeholder="如 2026 ADA 糖尿病诊疗指南" />
              </el-form-item>
              <el-form-item label="权威层级">
                <el-select v-model="uploadForm.authority_tier" style="width: 100%">
                  <el-option :value="1" label="Tier 1 - 国家级/国际学会权威指南" />
                  <el-option :value="2" label="Tier 2 - 高质量大型 RCT 临床研究" />
                  <el-option :value="3" label="Tier 3 - 专家共识与队列研究" />
                  <el-option :value="4" label="Tier 4 - 单中心观察性研究" />
                </el-select>
              </el-form-item>
              <el-form-item label="受众范围">
                <el-select v-model="uploadForm.audience_scope" style="width: 100%">
                  <el-option value="DOCTOR_ONLY" label="仅临床医护 (DOCTOR_ONLY)" />
                  <el-option value="PATIENT_FRIENDLY" label="患者友好科普 (PATIENT_FRIENDLY)" />
                  <el-option value="BOTH" label="医患通用 (BOTH)" />
                </el-select>
              </el-form-item>
              <el-form-item label="选择文件">
                <el-upload
                  ref="uploadRef"
                  :auto-upload="false"
                  :limit="1"
                  accept=".pdf,.doc,.docx,.txt,.md"
                  :on-change="handleFileChange"
                >
                  <template #trigger>
                    <el-button type="primary" :icon="Upload">选取本地文献文件</el-button>
                  </template>
                </el-upload>
              </el-form-item>
              <el-form-item>
                <el-button
                  type="primary"
                  :icon="Upload"
                  :loading="uploading"
                  @click="handleUploadKnowledge"
                >
                  开始解析上传
                </el-button>
              </el-form-item>
            </el-form>
          </el-card>

          <!-- URL Import Card -->
          <el-card class="box-card" shadow="never">
            <template #header>
              <div class="card-header">
                <h3>网络文献与指南 URL 导入</h3>
              </div>
            </template>

            <el-form :model="urlImportForm" label-width="110px" class="form-body">
              <el-form-item label="文献 URL">
                <el-input v-model="urlImportForm.url" placeholder="https://..." />
              </el-form-item>
              <el-form-item label="专病编码">
                <el-input v-model="urlImportForm.disease_code" placeholder="如 T2DM / HTN" />
              </el-form-item>
              <el-form-item label="权威层级">
                <el-select v-model="urlImportForm.authority_tier" style="width: 100%">
                  <el-option :value="1" label="Tier 1 - 国家级/国际学会权威指南" />
                  <el-option :value="2" label="Tier 2 - 高质量大型 RCT 临床研究" />
                  <el-option :value="3" label="Tier 3 - 专家共识与队列研究" />
                </el-select>
              </el-form-item>
              <el-form-item label="受众范围">
                <el-select v-model="urlImportForm.audience_scope" style="width: 100%">
                  <el-option value="DOCTOR_ONLY" label="仅临床医护 (DOCTOR_ONLY)" />
                  <el-option value="PATIENT_FRIENDLY" label="患者友好科普 (PATIENT_FRIENDLY)" />
                  <el-option value="BOTH" label="医患通用 (BOTH)" />
                </el-select>
              </el-form-item>
              <el-form-item>
                <el-button
                  type="primary"
                  :icon="Link"
                  :loading="importingUrl"
                  @click="handleImportUrl"
                >
                  导入网络文献
                </el-button>
              </el-form-item>
            </el-form>
          </el-card>
        </div>
      </el-tab-pane>

      <!-- Tab 3: Subscriptions & Sync -->
      <el-tab-pane label="文献订阅与同步" name="subscriptions">
        <div class="sync-grid">
          <!-- Create Subscription -->
          <el-card class="box-card" shadow="never">
            <template #header>
              <div class="card-header">
                <h3>创建专病文献订阅源</h3>
              </div>
            </template>

            <el-form :model="subscriptionForm" label-width="120px" class="form-body">
              <el-form-item label="连接器类型">
                <el-select v-model="subscriptionForm.connector_type" style="width: 100%">
                  <el-option value="PUBMED" label="PubMed 检索式连接器" />
                  <el-option value="RSS" label="医学期刊 RSS 订阅源" />
                  <el-option value="TRIAL" label="ClinicalTrials 临床试验源" />
                </el-select>
              </el-form-item>
              <el-form-item label="检索式或地址">
                <el-input
                  v-model="subscriptionForm.query_or_url"
                  placeholder="如 Diabetes Mellitus, Type 2[Mesh]"
                />
              </el-form-item>
              <el-form-item label="专病编码">
                <el-input v-model="subscriptionForm.disease_code" placeholder="如 T2DM" />
              </el-form-item>
              <el-form-item label="Cron 表达式">
                <el-input v-model="subscriptionForm.cron_expr" placeholder="如 0 0 * * *" />
              </el-form-item>
              <el-form-item label="单次最大抓取">
                <el-input v-model.number="subscriptionForm.max_items" type="number" />
              </el-form-item>
              <el-form-item>
                <el-button
                  type="primary"
                  :loading="creatingSub"
                  :icon="Connection"
                  @click="handleCreateSubscription"
                >
                  创建订阅源
                </el-button>
              </el-form-item>
            </el-form>
          </el-card>

          <!-- Trigger Sync -->
          <el-card class="box-card" shadow="never">
            <template #header>
              <div class="card-header">
                <h3>手动触发订阅源同步</h3>
              </div>
            </template>

            <div class="sync-trigger-box">
              <p class="sync-desc">
                输入订阅源 ID（如创建返回的 ID），即刻调度同步作业执行抓取与分词入库。
              </p>
              <div class="sync-input-row">
                <el-input
                  v-model="syncSubId"
                  data-testid="sync-sub-id-input"
                  placeholder="输入订阅源 ID，如 10"
                  class="sync-input"
                />
                <el-button
                  type="success"
                  data-testid="trigger-sync-btn"
                  :loading="syncing"
                  @click="handleTriggerSync"
                >
                  触发立即同步
                </el-button>
              </div>

              <div v-if="syncResult" class="sync-result-box">
                <el-alert
                  type="success"
                  :title="syncResult"
                  show-icon
                  :closable="false"
                />
              </div>
            </div>
          </el-card>
        </div>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<style scoped>
.knowledge-center-view {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.view-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.view-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--text);
}

.view-subtitle {
  font-size: 13px;
  color: var(--text-muted);
  margin-top: 4px;
}

.curation-grid,
.ingest-grid,
.sync-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
  margin-top: 10px;
}

@media (max-width: 1024px) {
  .curation-grid,
  .ingest-grid,
  .sync-grid {
    grid-template-columns: 1fr;
  }
}

.box-card {
  border-radius: var(--radius-md);
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.card-header h3 {
  font-size: 15px;
  font-weight: 600;
  margin: 0;
  color: var(--text);
}

.empty-state {
  padding: 32px;
  text-align: center;
  color: var(--text-muted);
  font-size: 13px;
  background: var(--bg);
  border-radius: var(--radius-sm);
  border: 1px dashed var(--border);
}

/* Curation List */
.curation-list,
.conflict-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.curation-item,
.conflict-item {
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: 14px;
  background: var(--surface);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.curation-top,
.conflict-top {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.doc-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text);
}

.triage-reason {
  font-size: 12px;
  color: var(--text-muted);
  background: var(--bg);
  padding: 6px 10px;
  border-radius: 4px;
}

.reason-label {
  font-weight: 600;
  margin-right: 4px;
}

.curation-actions,
.conflict-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 4px;
}

/* Conflict Item */
.frontier-alert-item {
  border-left: 4px solid var(--danger);
}

.conflict-docs {
  font-size: 12px;
  color: var(--text-muted);
}

.conflict-summary {
  font-size: 13px;
  color: var(--text);
  margin: 0;
  line-height: 1.5;
}

.tier1-protection-note {
  margin: 4px 0;
  font-size: 12px;
}

.native-file-input {
  font-size: 13px;
}

.sync-trigger-box {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.sync-desc {
  font-size: 13px;
  color: var(--text-muted);
  margin: 0;
}

.sync-input-row {
  display: flex;
  gap: 10px;
  align-items: center;
}

.sync-input {
  flex: 1;
}

.sync-result-box {
  margin-top: 10px;
}
</style>
