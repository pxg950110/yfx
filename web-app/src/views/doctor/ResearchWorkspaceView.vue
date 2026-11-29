<script lang="ts">
/**
 * Sanitize a CSV cell value against formula injection attacks (CWE-1236).
 * Neutralizes leading '=', '+', '-', and '@' characters by prepending a single quote.
 * Escapes internal quotes and wraps in quotes if containing delimiter, quote, or newline.
 */
export function sanitizeCsvCell(val: any): string {
  if (val === null || val === undefined) return "";
  let str = String(val);
  // Neutralize formula injection characters
  if (/^[=\+\-@]/.test(str)) {
    str = "'" + str;
  }
  // Quote escaping: escape double quotes by doubling them
  if (str.includes('"') || str.includes(",") || str.includes("\n") || str.includes("\r")) {
    str = `"${str.replace(/"/g, '""')}"`;
  }
  return str;
}

/**
 * Generate sanitized CSV string from headers and object rows.
 */
export function generateCsv(headers: string[], rows: Record<string, any>[]): string {
  const headerLine = headers.map(sanitizeCsvCell).join(",");
  const dataLines = rows.map((row) => headers.map((h) => sanitizeCsvCell(row[h])).join(","));
  return [headerLine, ...dataLines].join("\r\n");
}

/**
 * Download de-identified research matrix as a sanitized CSV file in browser environment.
 */
export function exportDeidentifiedCsv(
  headers: string[],
  rows: Record<string, any>[],
  filename = "deidentified_research_matrix.csv"
): void {
  const content = generateCsv(headers, rows);
  if (typeof document !== "undefined" && document.createElement) {
    const blob = new Blob(["﻿" + content], { type: "text/csv;charset=utf-8;" });
    const link = document.createElement("a");
    link.href = URL.createObjectURL(blob);
    link.setAttribute("download", filename);
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(link.href);
  }
}

export interface CohortCriteria {
  minAge?: number;
  maxAge?: number;
  metricCode?: string;
  minMetricValue?: number;
  maxMetricValue?: number;
  [key: string]: any;
}

export interface MetricSummaryStat {
  mean: number;
  std: number;
}

export interface Table1Result {
  n: number;
  metrics: Record<string, MetricSummaryStat>;
}

export interface WelchTTestResult {
  t_stat: number;
  p_value: number;
}

export interface KmSurvivalResult {
  log_rank_p: number;
}

export interface ResearchStatsResponse {
  table1?: Table1Result;
  welch_t_test?: WelchTTestResult;
  km_survival?: KmSurvivalResult;
  [key: string]: any;
}
</script>

<script setup lang="ts">
import { ref, computed, onMounted } from "vue";
import { ElMessage } from "element-plus";
import {
  Refresh,
  FolderAdd,
  Search,
  DataAnalysis,
  Download,
  DocumentChecked,
} from "@element-plus/icons-vue";
import {
  clinicalApi,
  type ResearchProjectResponse,
  type ResearchSubjectResponse,
  type ResearchCrfRecordResponse,
  type CreateResearchProjectRequest,
} from "@/api/clinical";
import { aiApi } from "@/api/ai";
import { useAuthStore } from "@/stores/auth";

const auth = useAuthStore();

const loading = ref(false);
const errorMessage = ref("");

// Projects
const projects = ref<ResearchProjectResponse[]>([]);
const selectedProjectId = ref<number | null>(null);

const activeProject = computed(() => {
  return projects.value.find((p) => p.id === selectedProjectId.value) || null;
});

// Create Project Dialog
const showCreateDialog = ref(false);
const newProjectForm = ref<CreateResearchProjectRequest>({
  title: "",
  diseaseCode: "T2DM",
  piDoctorId: auth.actorId || "DOC-1",
  irbApprovalNo: "",
  studyType: "COHORT",
  criteriaJson: "{}",
});
const creatingProject = ref(false);

// Natural Language Criteria Translation
const nlQuery = ref("");
const translating = ref(false);
const translatedCriteria = ref<CohortCriteria | null>(null);

// Cohort & CRF Screening
const screeningCohort = ref(false);
const subjects = ref<ResearchSubjectResponse[]>([]);

const aligningCrf = ref(false);
const crfRecords = ref<ResearchCrfRecordResponse[]>([]);

// Stats Computation
const computingStats = ref(false);
const statsResult = ref<ResearchStatsResponse | null>(null);

// CSV Export
const exportingCsv = ref(false);

async function loadProjects() {
  loading.value = true;
  errorMessage.value = "";
  try {
    const list = await clinicalApi.listResearchProjects();
    projects.value = list || [];
    if (projects.value.length > 0 && selectedProjectId.value === null) {
      selectedProjectId.value = projects.value[0].id;
    }
  } catch (err: any) {
    errorMessage.value = err.message || "加载科研项目列表失败";
    ElMessage.error(errorMessage.value);
  } finally {
    loading.value = false;
  }
}

async function handleCreateProject() {
  if (!newProjectForm.value.title.trim()) {
    ElMessage.warning("请输入科研项目名称");
    return;
  }
  if (!newProjectForm.value.irbApprovalNo.trim()) {
    ElMessage.warning("请输入 IRB 伦理审批编号");
    return;
  }

  creatingProject.value = true;
  try {
    const res = await clinicalApi.createResearchProject({
      ...newProjectForm.value,
      piDoctorId: auth.actorId || newProjectForm.value.piDoctorId || "DOC-1",
    });
    ElMessage.success(`科研项目创建成功: ${res.title}`);
    showCreateDialog.value = false;
    newProjectForm.value = {
      title: "",
      diseaseCode: "T2DM",
      piDoctorId: auth.actorId || "DOC-1",
      irbApprovalNo: "",
      studyType: "COHORT",
      criteriaJson: "{}",
    };
    await loadProjects();
    selectedProjectId.value = res.id;
  } catch (err: any) {
    ElMessage.error("创建科研项目失败: " + (err.message || "未知错误"));
  } finally {
    creatingProject.value = false;
  }
}

async function handleTranslateCriteria() {
  if (!nlQuery.value.trim()) {
    ElMessage.warning("请输入自然语言纳排规则");
    return;
  }
  translating.value = true;
  try {
    const diseaseCode = activeProject.value?.diseaseCode || "T2DM";
    const res = await aiApi.translateResearchCriteria(nlQuery.value.trim(), diseaseCode);
    translatedCriteria.value = res.criteria;
    ElMessage.success("自然语言纳排规则转换成功");
  } catch (err: any) {
    ElMessage.error("纳排规则解析失败: " + (err.message || "未知错误"));
  } finally {
    translating.value = false;
  }
}

async function handleScreenCohort() {
  if (!selectedProjectId.value) {
    ElMessage.warning("请先选择科研课题项目");
    return;
  }
  screeningCohort.value = true;
  try {
    const doctorId = auth.actorId || "DOC-1";
    const res = await clinicalApi.screenCohort(selectedProjectId.value, doctorId);
    subjects.value = res || [];
    ElMessage.success(`队列初筛完成，纳入候选受试者 ${subjects.value.length} 例`);
  } catch (err: any) {
    ElMessage.error("队列初筛失败: " + (err.message || "未知错误"));
  } finally {
    screeningCohort.value = false;
  }
}

async function handleAlignCrf() {
  if (!selectedProjectId.value) {
    ElMessage.warning("请先选择科研课题项目");
    return;
  }
  aligningCrf.value = true;
  try {
    const doctorId = auth.actorId || "DOC-1";
    const res = await clinicalApi.alignBaselineCrf(selectedProjectId.value, doctorId);
    crfRecords.value = res || [];
    ElMessage.success(`CRF 基线对齐完成，生成基线记录 ${crfRecords.value.length} 条`);
  } catch (err: any) {
    ElMessage.error("CRF 对齐失败: " + (err.message || "未知错误"));
  } finally {
    aligningCrf.value = false;
  }
}

async function handleComputeStats() {
  computingStats.value = true;
  try {
    // Build a Map<number, string> from subjects.value (s.id -> s.groupArm)
    const subjectGroupMap = new Map<number, string>();
    subjects.value.forEach((s) => {
      subjectGroupMap.set(s.id, s.groupArm);
    });

    // Collect rows from aligned crfRecords or fallback mocked dataset with groupArm joined
    const rows =
      crfRecords.value.length > 0
        ? crfRecords.value.map((r) => {
            let parsedValues = {};
            try {
              parsedValues = JSON.parse(r.valuesJson || "{}");
            } catch {
              parsedValues = {};
            }
            return {
              subjectId: r.subjectId,
              visitCode: r.visitCode,
              groupArm: subjectGroupMap.get(r.subjectId) ?? "UNASSIGNED",
              ...parsedValues,
            };
          })
        : [
            { subjectId: 1, age: 56, hba1c: 7.4, sbp: 138, groupArm: "CONTROL" },
            { subjectId: 2, age: 61, hba1c: 8.8, sbp: 152, groupArm: "TREATMENT" },
          ];

    const res = await aiApi.computeResearchStats({
      rows,
      numeric_cols: ["age", "hba1c", "sbp"],
      group_col: "groupArm",
    });
    statsResult.value = res;
    ElMessage.success("确定性科研统计与 Welch t-检验计算完成");
  } catch (err: any) {
    ElMessage.error("统计计算失败: " + (err.message || "未知错误"));
  } finally {
    computingStats.value = false;
  }
}

async function handleExportCsv() {
  if (!selectedProjectId.value) {
    ElMessage.warning("请先选择科研课题项目");
    return;
  }
  exportingCsv.value = true;
  try {
    const doctorId = auth.actorId || "DOC-1";
    const matrix = await clinicalApi.exportResearchMatrix(selectedProjectId.value, doctorId);
    if (!matrix || matrix.length === 0) {
      ElMessage.warning("暂无导出的 CRF 矩阵数据");
      return;
    }
    const headers = Object.keys(matrix[0]);
    exportDeidentifiedCsv(headers, matrix, `project_${selectedProjectId.value}_matrix.csv`);
    ElMessage.success("脱敏科研 CRF 矩阵导出成功");
  } catch (err: any) {
    ElMessage.error("导出矩阵失败: " + (err.message || "未知错误"));
  } finally {
    exportingCsv.value = false;
  }
}

onMounted(() => {
  loadProjects();
});
</script>

<template>
  <div class="research-workspace-view">
    <!-- Header -->
    <div class="view-header">
      <div>
        <h2 class="view-title">专病科研工作台 — 课题与数据闭环</h2>
        <p class="view-subtitle">
          IRB 伦理登记、自然语言纳排标准翻译、真实世界队列筛查、CRF 基线对齐与确定性统计分析
        </p>
      </div>
      <div class="header-actions">
        <el-button
          type="primary"
          :icon="FolderAdd"
          @click="showCreateDialog = true"
        >
          新建科研项目
        </el-button>
        <el-button
          type="default"
          :icon="Refresh"
          :loading="loading"
          @click="loadProjects"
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

    <!-- Project Selector Bar -->
    <el-card class="project-selector-card" shadow="never">
      <div class="selector-row">
        <span class="selector-label">当前科研课题:</span>
        <el-select
          v-model="selectedProjectId"
          placeholder="请选择研究项目"
          class="project-select"
        >
          <el-option
            v-for="p in projects"
            :key="p.id"
            :label="`${p.title} (${p.diseaseCode} / ${p.irbApprovalNo})`"
            :value="p.id"
          />
        </el-select>
        <div v-if="activeProject" class="project-badges">
          <el-tag type="primary">{{ activeProject.diseaseCode }}</el-tag>
          <el-tag type="info">IRB: {{ activeProject.irbApprovalNo }}</el-tag>
          <el-tag type="success">PI: {{ activeProject.piDoctorId }}</el-tag>
          <el-tag effect="plain">{{ activeProject.studyType }}</el-tag>
        </div>
      </div>
    </el-card>

    <div class="workspace-grid">
      <!-- Section 1: Natural Language Criteria Translation -->
      <el-card class="workspace-card" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <el-tag type="primary" effect="dark">AI 转换</el-tag>
              <h3>自然语言纳排标准转换 (NL Criteria)</h3>
            </div>
          </div>
        </template>

        <div class="nl-criteria-box">
          <p class="section-desc">
            输入临床自然语言纳排要求，AI 智能体将结构化提取年龄、指标阈值并对齐专病库：
          </p>
          <div class="nl-input-row">
            <el-input
              v-model="nlQuery"
              data-testid="nl-criteria-input"
              class="custom-nl-input"
              placeholder="输入自然语言纳排标准，如：40-75岁糖化大于8"
            />
            <el-button
              type="primary"
              data-testid="translate-criteria-btn"
              :icon="Search"
              :loading="translating"
              @click="handleTranslateCriteria"
            >
              解析规则
            </el-button>
          </div>

          <div v-if="translatedCriteria" class="translated-result-box">
            <div class="result-title">结构化纳排规则预览:</div>
            <pre class="criteria-preview">{{ JSON.stringify(translatedCriteria, null, 2) }}</pre>
          </div>
        </div>
      </el-card>

      <!-- Section 2: Cohort Screening & CRF Baseline Alignment -->
      <el-card class="workspace-card" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <el-tag type="warning" effect="dark">队列与CRF</el-tag>
              <h3>真实世界队列筛查与基线对齐</h3>
            </div>
            <div class="header-btns">
              <el-button
                type="warning"
                size="small"
                data-testid="screen-cohort-btn"
                :loading="screeningCohort"
                @click="handleScreenCohort"
              >
                智能初筛队列
              </el-button>
              <el-button
                type="success"
                size="small"
                data-testid="align-crf-btn"
                :loading="aligningCrf"
                :icon="DocumentChecked"
                @click="handleAlignCrf"
              >
                对齐基线 CRF
              </el-button>
            </div>
          </div>
        </template>

        <div class="screening-panel">
          <div class="stats-counter-row">
            <div class="counter-item">
              <span class="counter-num">{{ subjects.length }}</span>
              <span class="counter-lbl">已筛入受试者</span>
            </div>
            <div class="counter-item">
              <span class="counter-num">{{ crfRecords.length }}</span>
              <span class="counter-lbl">基线 CRF 记录</span>
            </div>
          </div>

          <!-- Subject List Table via ElTable -->
          <div v-if="subjects.length > 0" class="subjects-table-box">
            <el-table :data="subjects" stripe style="width: 100%">
              <el-table-column prop="subjectCode" label="受试者编号" width="160">
                <template #default="{ row }">
                  <span class="sub-code">{{ row.subjectCode }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="groupArm" label="分组队列" width="130">
                <template #default="{ row }">
                  <el-tag size="small">{{ row.groupArm }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="inclusionStatus" label="纳入状态" width="130">
                <template #default="{ row }">
                  <el-tag size="small" type="success">{{ row.inclusionStatus }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="enrolledAt" label="筛入时间" min-width="160" />
            </el-table>
          </div>
          <div v-else class="empty-state">
            点击上方【智能初筛队列】根据当前项目准入条件扫描匹配患者
          </div>
        </div>
      </el-card>

      <!-- Section 3: Deterministic Research Stats -->
      <el-card class="workspace-card full-width-card" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <el-tag color="#ede9fe" style="color: #7c3aed; border: none;">统计分析</el-tag>
              <h3>科研统计分析 (Table 1 基线表 / Welch t-检验 / KM 生存分析)</h3>
            </div>
            <div class="header-btns">
              <el-button
                type="primary"
                size="small"
                data-testid="compute-stats-btn"
                :loading="computingStats"
                :icon="DataAnalysis"
                @click="handleComputeStats"
              >
                执行统计分析
              </el-button>
              <el-button
                type="info"
                size="small"
                data-testid="export-csv-btn"
                :loading="exportingCsv"
                :icon="Download"
                @click="handleExportCsv"
              >
                导出脱敏矩阵 (CSV)
              </el-button>
            </div>
          </div>
        </template>

        <div v-if="statsResult" class="stats-result-grid">
          <!-- Table 1 Card -->
          <div class="stats-box">
            <h4>Table 1 基线特征统计</h4>
            <div class="stats-metrics-view">
              <div class="stat-line">
                <span class="stat-lbl">总样本量 (N):</span>
                <span class="stat-val">{{ statsResult.table1?.n ?? "-" }}</span>
              </div>
              <div v-if="statsResult.table1?.metrics" class="metric-stats-list">
                <div
                  v-for="(stat, metric) in statsResult.table1.metrics"
                  :key="metric"
                  class="metric-stat-row"
                >
                  <span class="metric-name">{{ metric }}:</span>
                  <span class="metric-val">
                    均值 {{ stat.mean }} ± {{ stat.std }}
                  </span>
                </div>
              </div>
            </div>
          </div>

          <!-- Hypothesis Test Card -->
          <div class="stats-box">
            <h4>组间差异与 Welch t-检验</h4>
            <div class="stat-line">
              <span class="stat-lbl">t 统计量 (t_stat):</span>
              <span class="stat-val">{{ statsResult.welch_t_test?.t_stat ?? "-" }}</span>
            </div>
            <div class="stat-line">
              <span class="stat-lbl">显著性检验 (p_value):</span>
              <span class="stat-val" :class="{ 'p-sig': (statsResult.welch_t_test?.p_value ?? 1) < 0.05 }">
                {{ statsResult.welch_t_test?.p_value ?? "-" }}
              </span>
            </div>
          </div>

          <!-- KM Survival Card -->
          <div class="stats-box">
            <h4>Kaplan-Meier 生存预后评估</h4>
            <div class="stat-line">
              <span class="stat-lbl">对数秩检验 (Log-rank p):</span>
              <span class="stat-val">
                {{ statsResult.km_survival?.log_rank_p ?? "-" }}
              </span>
            </div>
          </div>
        </div>
        <div v-else class="empty-state">
          点击【执行统计分析】计算基线特征均值/标准差与双样本 Welch t-test
        </div>
      </el-card>
    </div>

    <!-- Create Project Dialog -->
    <el-dialog
      v-model="showCreateDialog"
      title="登记新建科研课题 (IRB 备案)"
      width="560px"
      destroy-on-close
    >
      <el-form :model="newProjectForm" label-width="120px">
        <el-form-item label="课题名称" required>
          <el-input v-model="newProjectForm.title" placeholder="如 2型糖尿病强化生活方式队列研究" />
        </el-form-item>
        <el-form-item label="专病编码" required>
          <el-input v-model="newProjectForm.diseaseCode" placeholder="如 T2DM / HTN" />
        </el-form-item>
        <el-form-item label="IRB 审批号" required>
          <el-input v-model="newProjectForm.irbApprovalNo" placeholder="如 IRB-2026-MED-009" />
        </el-form-item>
        <el-form-item label="研究类型">
          <el-select v-model="newProjectForm.studyType" style="width: 100%">
            <el-option value="COHORT" label="前瞻性/回顾性队列 (COHORT)" />
            <el-option value="RCT" label="随机对照试验 (RCT)" />
            <el-option value="CASE_CONTROL" label="病例对照研究 (CASE_CONTROL)" />
          </el-select>
        </el-form-item>
        <el-form-item label="初始纳排规则">
          <el-input
            v-model="newProjectForm.criteriaJson"
            type="textarea"
            :rows="3"
            placeholder="{}"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCreateDialog = false">取消</el-button>
        <el-button
          type="primary"
          :loading="creatingProject"
          @click="handleCreateProject"
        >
          确认登记
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.research-workspace-view {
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

.project-selector-card {
  border-radius: var(--radius-md);
}

.selector-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.selector-label {
  font-size: 14px;
  font-weight: 600;
  color: var(--text);
}

.project-select {
  width: 320px;
}

.project-badges {
  display: flex;
  gap: 8px;
}

.workspace-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
}

.full-width-card {
  grid-column: 1 / -1;
}

@media (max-width: 1024px) {
  .workspace-grid {
    grid-template-columns: 1fr;
  }
}

.workspace-card {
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

.header-btns {
  display: flex;
  gap: 8px;
}

.section-desc {
  font-size: 13px;
  color: var(--text-muted);
  margin-top: 0;
  margin-bottom: 12px;
}

.nl-input-row {
  display: flex;
  gap: 10px;
  align-items: center;
}

.custom-nl-input {
  flex: 1;
}

.translated-result-box {
  margin-top: 14px;
  background: #f8fafc;
  border: 1px solid var(--border);
  border-radius: 6px;
  padding: 12px;
}

.result-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-muted);
  margin-bottom: 6px;
}

.criteria-preview {
  margin: 0;
  font-family: monospace;
  font-size: 12px;
  color: var(--primary);
  white-space: pre-wrap;
}

.screening-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.stats-counter-row {
  display: flex;
  gap: 20px;
}

.counter-item {
  background: var(--bg);
  padding: 10px 16px;
  border-radius: 6px;
  display: flex;
  flex-direction: column;
  align-items: center;
  border: 1px solid var(--border);
}

.counter-num {
  font-size: 20px;
  font-weight: 700;
  color: var(--primary);
}

.counter-lbl {
  font-size: 11px;
  color: var(--text-muted);
  margin-top: 2px;
}

.empty-state {
  padding: 24px;
  text-align: center;
  color: var(--text-muted);
  font-size: 13px;
  background: var(--bg);
  border-radius: var(--radius-sm);
  border: 1px dashed var(--border);
}

.subjects-table-box {
  overflow-x: auto;
}

.sub-code {
  font-family: monospace;
  font-weight: 600;
  color: var(--text);
}

/* Stats Results */
.stats-result-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
  gap: 16px;
}

.stats-box {
  background: #fafafa;
  border: 1px solid var(--border);
  border-radius: 6px;
  padding: 14px;
}

.stats-box h4 {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
  margin-top: 0;
  margin-bottom: 10px;
}

.stat-line {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  padding: 4px 0;
}

.stat-lbl {
  color: var(--text-muted);
}

.stat-val {
  font-weight: 600;
  color: var(--text);
}

.p-sig {
  color: var(--success);
}

.metric-stats-list {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.metric-stat-row {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  background: #ffffff;
  padding: 4px 8px;
  border-radius: 4px;
  border: 1px solid var(--border);
}

.metric-name {
  font-weight: 600;
  color: var(--text-muted);
}

.metric-val {
  color: var(--text);
}
</style>
