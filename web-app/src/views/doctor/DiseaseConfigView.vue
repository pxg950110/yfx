<script setup lang="ts">
import { ref, onMounted } from "vue";
import { ElMessage } from "element-plus";
import { Refresh, Plus, Setting } from "@element-plus/icons-vue";
import {
  clinicalApi,
  type DiseaseTemplateResponse,
  type MetricDefinitionResponse,
  type CreateDiseaseRequest,
} from "@/api/clinical";

const loading = ref(false);
const errorMessage = ref("");

// Disease templates
const diseases = ref<DiseaseTemplateResponse[]>([]);
const selectedDisease = ref<DiseaseTemplateResponse | null>(null);

// Metrics for selected disease
const metricsLoading = ref(false);
const metricDefinitions = ref<MetricDefinitionResponse[]>([]);

// Create Disease Form
const showCreateForm = ref(true);
const createForm = ref<CreateDiseaseRequest>({
  code: "",
  name: "",
  version: "1.0",
  skillKey: "",
  screeningRulesJson: "{}",
  status: "ACTIVE",
});
const creating = ref(false);

async function loadDiseases(preferredCode?: string) {
  loading.value = true;
  errorMessage.value = "";
  try {
    const list = await clinicalApi.listDiseases();
    diseases.value = list || [];
    if (diseases.value.length > 0) {
      const target = preferredCode
        ? diseases.value.find((d) => d.code === preferredCode) || diseases.value[0]
        : diseases.value[0];
      await handleSelectDisease(target);
    } else {
      selectedDisease.value = null;
      metricDefinitions.value = [];
    }
  } catch (err: any) {
    errorMessage.value = err.message || "加载病种配置列表失败";
    ElMessage.error(errorMessage.value);
  } finally {
    loading.value = false;
  }
}

async function handleSelectDisease(disease: DiseaseTemplateResponse) {
  selectedDisease.value = disease;
  metricsLoading.value = true;
  try {
    const data = await clinicalApi.getDiseaseMetrics(disease.code);
    metricDefinitions.value = data?.metrics || [];
  } catch (err: any) {
    ElMessage.error(`加载病种 ${disease.code} 指标定义失败: ` + (err.message || "未知错误"));
    metricDefinitions.value = [];
  } finally {
    metricsLoading.value = false;
  }
}

async function handleCreateDisease() {
  if (!createForm.value.code.trim()) {
    ElMessage.warning("请输入病种唯一编码 (如 HTN / T2DM)");
    return;
  }
  if (!createForm.value.name.trim()) {
    ElMessage.warning("请输入病种标准名称");
    return;
  }
  if (!createForm.value.skillKey.trim()) {
    ElMessage.warning("请输入 AI 专家智能体 Skill Key");
    return;
  }

  creating.value = true;
  try {
    const res = await clinicalApi.createDisease({
      ...createForm.value,
      version: createForm.value.version || "1.0",
      status: createForm.value.status || "ACTIVE",
    });
    ElMessage.success(`专病模板创建成功: ${res.name} (${res.code})`);
    createForm.value = {
      code: "",
      name: "",
      version: "1.0",
      skillKey: "",
      screeningRulesJson: "{}",
      status: "ACTIVE",
    };
    showCreateForm.value = false;
    await loadDiseases(res.code);
  } catch (err: any) {
    ElMessage.error("创建病种模板失败: " + (err.message || "未知错误"));
  } finally {
    creating.value = false;
  }
}

onMounted(() => {
  loadDiseases();
});
</script>

<template>
  <div class="disease-config-view">
    <!-- Header -->
    <div class="view-header">
      <div>
        <h2 class="view-title">专病模板与指标阈值配置中心</h2>
        <p class="view-subtitle">
          定义专病临床知识库模型、映射 AI 专家技能 (skillKey) 与多级预警/危急指标阈值
        </p>
      </div>
      <div class="header-actions">
        <el-button
          type="primary"
          :icon="Plus"
          @click="showCreateForm = !showCreateForm"
        >
          {{ showCreateForm ? "收起创建" : "新建专病模板" }}
        </el-button>
        <el-button
          type="default"
          :icon="Refresh"
          :loading="loading"
          @click="loadDiseases()"
        >
          刷新
        </el-button>
      </div>
    </div>

    <el-alert
      v-if="errorMessage"
      type="error"
      :title="errorMessage"
      show-icon
      :closable="false"
      class="state-alert"
    />

    <!-- Create Disease Form Card -->
    <el-card v-if="showCreateForm" class="create-card" shadow="never">
      <template #header>
        <div class="card-header">
          <h3>登记新建专病模板 (Disease Template)</h3>
        </div>
      </template>

      <el-form :model="createForm" label-width="140px" class="create-disease-form">
        <el-form-item label="病种编码 (code) *" required>
          <el-input
            v-model="createForm.code"
            data-testid="disease-code-input"
            placeholder="如 HTN / CAD / CKD"
          />
        </el-form-item>
        <el-form-item label="专病名称 (name) *" required>
          <el-input
            v-model="createForm.name"
            data-testid="disease-name-input"
            placeholder="如 原发性高血压"
          />
        </el-form-item>
        <el-form-item label="AI 技能 (skillKey) *" required>
          <el-input
            v-model="createForm.skillKey"
            data-testid="disease-skill-input"
            placeholder="如 hypertension-expert"
          />
        </el-form-item>
        <el-form-item label="版本号 (version)">
          <el-input
            v-model="createForm.version"
            placeholder="1.0"
          />
        </el-form-item>
        <el-form-item label="初筛规则 (JSON)">
          <el-input
            v-model="createForm.screeningRulesJson"
            type="textarea"
            :rows="2"
            placeholder="{}"
          />
        </el-form-item>
        <el-form-item>
          <el-button
            type="primary"
            data-testid="create-disease-btn"
            :loading="creating"
            @click="handleCreateDisease"
          >
            确认创建专病模板
          </el-button>
          <el-button @click="showCreateForm = false">取消</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <div class="layout-grid">
      <!-- Left Column: Disease Template List -->
      <el-card class="layout-card diseases-list-card" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <el-tag type="primary">专病库</el-tag>
              <h3>专病知识模板 ({{ diseases.length }})</h3>
            </div>
          </div>
        </template>

        <div v-if="diseases.length === 0" class="empty-state">
          暂无已配置的专病模板，点击上方【新建专病模板】添加
        </div>

        <div v-else class="disease-list">
          <div
            v-for="d in diseases"
            :key="d.id"
            class="disease-item"
            :class="{ active: selectedDisease?.code === d.code }"
            :data-testid="`select-disease-${d.code}`"
            @click="handleSelectDisease(d)"
          >
            <div class="disease-main-info">
              <span class="disease-name">{{ d.name }}</span>
              <el-tag size="small" type="primary" effect="plain">{{ d.code }}</el-tag>
              <el-tag size="small" type="success" effect="plain">v{{ d.version }}</el-tag>
            </div>
            <div class="skill-key-row">
              <el-icon><Setting /></el-icon>
              <span class="skill-key-label">Skill Key:</span>
              <span class="skill-key-val">{{ d.skillKey }}</span>
            </div>
          </div>
        </div>
      </el-card>

      <!-- Right Column: Metric Definitions & Thresholds -->
      <el-card class="layout-card metrics-card" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <el-tag type="warning">指标规范</el-tag>
              <h3>
                {{ selectedDisease ? `${selectedDisease.name} (${selectedDisease.code}) — 临床指标阈值规范` : "指标阈值规范" }}
              </h3>
            </div>
            <div v-if="selectedDisease" class="disease-skill-badge">
              <el-tag color="#ede9fe" style="color: #7c3aed; border: none;">
                专家技能: {{ selectedDisease.skillKey }}
              </el-tag>
            </div>
          </div>
        </template>

        <div v-if="!selectedDisease" class="empty-state">
          请从左侧选择专病模板以查看指标定义
        </div>

        <div v-else v-loading="metricsLoading" class="metrics-content">
          <!-- Disease Screening Rules Banner -->
          <div class="screening-rules-box">
            <span class="box-lbl">智能入组初筛规则:</span>
            <code class="code-block">{{ selectedDisease.screeningRulesJson }}</code>
          </div>

          <!-- Metrics Table -->
          <div v-if="metricDefinitions.length === 0" class="empty-state">
            当前专病模板尚未配置指标阈值字典
          </div>

          <div v-else class="table-container">
            <el-table :data="metricDefinitions" stripe style="width: 100%">
              <el-table-column prop="name" label="指标名称" min-width="120">
                <template #default="{ row }">
                  <span class="metric-name">{{ row.name }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="code" label="代码" width="100">
                <template #default="{ row }">
                  <span class="metric-code-cell">{{ row.code }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="unit" label="单位" width="90">
                <template #default="{ row }">
                  <span class="unit-cell">{{ row.unit }}</span>
                </template>
              </el-table-column>
              <el-table-column label="正常参考范围" min-width="140">
                <template #default="{ row }">
                  <span v-if="row.normalMin !== null && row.normalMax !== null" class="range-tag normal-range">
                    {{ row.normalMin }} ~ {{ row.normalMax }}
                  </span>
                  <span v-else class="text-muted">-</span>
                </template>
              </el-table-column>
              <el-table-column label="预警区间 (WARN)" min-width="140">
                <template #default="{ row }">
                  <span v-if="row.warnLow !== null || row.warnHigh !== null" class="range-tag warn-range">
                    {{ row.warnLow ?? "min" }} ~ {{ row.warnHigh ?? "max" }}
                  </span>
                  <span v-else class="text-muted">-</span>
                </template>
              </el-table-column>
              <el-table-column label="危急值阈值 (CRITICAL)" min-width="180">
                <template #default="{ row }">
                  <span v-if="row.criticalLow !== null || row.criticalHigh !== null" class="range-tag critical-range">
                    &lt; {{ row.criticalLow ?? "-" }} 或 &gt; {{ row.criticalHigh ?? "-" }}
                  </span>
                  <span v-else class="text-muted">-</span>
                </template>
              </el-table-column>
            </el-table>
          </div>
        </div>
      </el-card>
    </div>
  </div>
</template>

<style scoped>
.disease-config-view {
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

.header-actions {
  display: flex;
  gap: 10px;
}

.create-card {
  border-radius: var(--radius-md);
  background: #fdfdfd;
}

.create-disease-form {
  max-width: 680px;
}

.layout-grid {
  display: grid;
  grid-template-columns: 340px 1fr;
  gap: 20px;
}

@media (max-width: 1024px) {
  .layout-grid {
    grid-template-columns: 1fr;
  }
}

.layout-card {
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

/* Disease list */
.disease-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.disease-item {
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: 12px 14px;
  background: var(--surface);
  cursor: pointer;
  transition: all 0.2s ease;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.disease-item:hover {
  border-color: var(--primary-light);
  background: #f8fafc;
}

.disease-item.active {
  border-color: var(--primary);
  background: #f0f7ff;
}

.disease-main-info {
  display: flex;
  align-items: center;
  gap: 8px;
}

.disease-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text);
}

.skill-key-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-muted);
}

.skill-key-label {
  font-weight: 500;
}

.skill-key-val {
  font-family: monospace;
  color: #7c3aed;
  font-weight: 600;
}

/* Metrics content */
.metrics-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.screening-rules-box {
  background: var(--bg);
  border: 1px solid var(--border);
  border-radius: 6px;
  padding: 10px 14px;
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 12px;
}

.box-lbl {
  font-weight: 600;
  color: var(--text-muted);
  white-space: nowrap;
}

.code-block {
  font-family: monospace;
  color: var(--text);
  overflow-x: auto;
}

.table-container {
  overflow-x: auto;
}

.metric-name {
  font-weight: 600;
  color: var(--text);
}

.metric-code-cell {
  font-family: monospace;
  font-weight: 600;
  color: var(--primary);
}

.unit-cell {
  color: var(--text-muted);
  font-size: 12px;
}

.range-tag {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 4px;
  font-size: 12px;
  font-family: monospace;
}

.normal-range {
  background: #f0fdf4;
  color: #166534;
  border: 1px solid #bbf7d0;
}

.warn-range {
  background: #fffbeb;
  color: #b45309;
  border: 1px solid #fde68a;
}

.critical-range {
  background: #fef2f2;
  color: #b91c1c;
  border: 1px solid #fecaca;
  font-weight: 600;
}

.text-muted {
  color: var(--text-muted);
}
</style>
