<script setup lang="ts">
import { ref, computed, onMounted, getCurrentInstance } from "vue";
import { useRoute } from "vue-router";
import { ElMessage } from "element-plus";
import {
  Opportunity,
  ArrowLeft,
  CircleCheck,
  CircleClose,
  Plus,
} from "@element-plus/icons-vue";
import {
  clinicalApi,
  type PatientProfileResponse,
  type InterventionDraftResponse,
  type MetricRecordResponse,
  type PatientEnrollmentResponse,
  type DiseaseTemplateResponse,
} from "@/api/clinical";
import { useAuthStore } from "@/stores/auth";
import MetricTrendChart, { type TrendRecord } from "@/components/MetricTrendChart.vue";
import CopilotDrawer from "@/components/CopilotDrawer.vue";

const auth = useAuthStore();
const route = useRoute();
const instance = getCurrentInstance();

const patientId = computed(() => {
  const paramId = route?.params?.id || (instance?.proxy as any)?.$route?.params?.id;
  return paramId ? String(paramId) : "1";
});

const loading = ref(true);
const errorMessage = ref("");

const patient = ref<PatientProfileResponse | null>(null);
const interventions = ref<InterventionDraftResponse[]>([]);
const enrollments = ref<PatientEnrollmentResponse[]>([]);
const diseases = ref<DiseaseTemplateResponse[]>([]);
const copilotVisible = ref(false);

// Metric trend records (default mock / loaded records for demonstration)
const metricRecords = ref<TrendRecord[]>([
  { measuredAt: "2026-01-01 08:00", valueNum: 7.4, unit: "mmol/L", metricCode: "fbg" },
  { measuredAt: "2026-01-02 08:15", valueNum: 6.8, unit: "mmol/L", metricCode: "fbg" },
  { measuredAt: "2026-01-03 07:50", valueNum: 8.1, unit: "mmol/L", metricCode: "fbg" },
  { measuredAt: "2026-01-04 08:10", valueNum: 6.2, unit: "mmol/L", metricCode: "fbg" },
  { measuredAt: "2026-01-05 08:05", valueNum: 5.9, unit: "mmol/L", metricCode: "fbg" },
]);

// Direct metric input state
const newMetricValue = ref<number | "">("");
const newMetricCode = ref("fbg");
const newMetricUnit = ref("mmol/L");

const baselineData = computed(() => {
  if (!patient.value?.baselineJson) return {};
  try {
    return JSON.parse(patient.value.baselineJson);
  } catch {
    return {};
  }
});

const activeDiseaseCode = computed(() => {
  if (enrollments.value.length > 0) {
    const active = enrollments.value.find((e) => e.screeningStatus === "ACTIVE") || enrollments.value[0];
    const d = diseases.value.find((dis) => dis.id === active.diseaseId);
    if (d) return d.code;
  }
  return "T2DM";
});

function resolveDiseaseCode(metricCode: string): string {
  const code = (metricCode || "").toLowerCase();
  if (code === "sbp" || code === "dbp" || code === "heart_rate") {
    return "HTN";
  }
  if (code.includes("glucose") || code === "fbg" || code === "pbg" || code === "hba1c") {
    return "T2DM";
  }
  if (code === "egfr" || code === "uacr" || code.includes("egfr") || code.includes("uacr")) {
    return "CKD";
  }
  return activeDiseaseCode.value || "T2DM";
}

const inferDiseaseCode = resolveDiseaseCode;

async function loadPatientData() {
  loading.value = true;
  errorMessage.value = "";
  patient.value = null;

  try {
    const idNum = parseInt(patientId.value, 10);
    const [patientList, draftList, metricList, enrollmentList, diseaseList] = await Promise.all([
      clinicalApi.listPatients(),
      clinicalApi.listInterventions(idNum, "DOCTOR", auth.actorId || "DOC-1"),
      clinicalApi.listPatientMetrics(idNum).catch(() => [] as MetricRecordResponse[]),
      clinicalApi.listPatientEnrollments(idNum).catch(() => [] as PatientEnrollmentResponse[]),
      clinicalApi.listDiseases().catch(() => [] as DiseaseTemplateResponse[]),
    ]);

    const foundPatient = patientList.find((p) => p.id === idNum) ?? null;
    if (!foundPatient) {
      errorMessage.value = "未找到对应患者档案";
      patient.value = null;
    } else {
      patient.value = foundPatient;
    }

    interventions.value = draftList || [];
    enrollments.value = enrollmentList || [];
    diseases.value = diseaseList || [];

    if (metricList && metricList.length > 0) {
      metricRecords.value = metricList.map((m) => ({
        measuredAt: m.measuredAt,
        valueNum: m.valueNum,
        unit: m.unit,
        metricCode: m.metricCode,
      }));
    }
  } catch (err: any) {
    errorMessage.value = err.message || "加载患者 360 视图失败";
    ElMessage.error(errorMessage.value);
  } finally {
    loading.value = false;
  }
}

async function handleReviewIntervention(draftId: number, approved: boolean) {
  try {
    const res = await clinicalApi.reviewIntervention(draftId, {
      doctorId: auth.actorId || "DOC-1",
      approved,
    });
    // Update local state
    const index = interventions.value.findIndex((d) => d.id === draftId);
    if (index !== -1) {
      interventions.value[index] = { ...interventions.value[index], status: res.status };
    }
    ElMessage.success(`干预方案已${approved ? "批准下发" : "驳回"}`);
  } catch (err: any) {
    ElMessage.error(`审核${approved ? "通过" : "拒绝"}失败: ` + (err.message || "未知错误"));
  }
}

async function handleAddMetric() {
  if (newMetricValue.value === "" || isNaN(Number(newMetricValue.value))) return;
  const num = Number(newMetricValue.value);
  try {
    const now = new Date().toISOString();
    const resolvedDisease = resolveDiseaseCode(newMetricCode.value);
    await clinicalApi.recordDirectMetric({
      patientId: parseInt(patientId.value, 10),
      diseaseCode: resolvedDisease,
      metricCode: newMetricCode.value,
      value: num,
      unit: newMetricUnit.value,
      measuredAt: now,
    });
    metricRecords.value.push({
      measuredAt: now,
      valueNum: num,
      unit: newMetricUnit.value,
      metricCode: newMetricCode.value,
    });
    newMetricValue.value = "";
    ElMessage.success("指标录入成功");
  } catch (err: any) {
    ElMessage.error("录入指标失败: " + (err.message || "未知错误"));
  }
}

function parseDraftContent(contentJson: string) {
  try {
    const obj = JSON.parse(contentJson);
    return {
      title: obj.title || "临床干预建议草案",
      text: obj.text || obj.message || contentJson,
    };
  } catch {
    return {
      title: "临床干预建议草案",
      text: contentJson,
    };
  }
}

function parseCitations(citationsJson: string): string[] {
  try {
    const parsed = JSON.parse(citationsJson);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

onMounted(() => {
  loadPatientData();
});
</script>

<template>
  <div class="patient-360-view">
    <!-- Top Action Bar -->
    <div class="page-header">
      <div class="header-left">
        <router-link to="/doctor/queue" class="back-link">
          <el-icon><ArrowLeft /></el-icon> 返回患者队列
        </router-link>
        <h2 class="page-title">患者 360 度临床全景视图</h2>
      </div>

      <div class="header-actions">
        <el-button
          type="primary"
          data-testid="toggle-copilot"
          class="btn-copilot"
          :icon="Opportunity"
          @click="copilotVisible = !copilotVisible"
        >
          AI 决策 Copilot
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

    <div v-loading="loading" class="main-body">
      <div v-if="patient" class="view-content">
        <!-- Patient Profile Hero Card -->
        <el-card class="profile-card" shadow="never">
          <div class="profile-wrapper">
            <div class="profile-main">
              <div class="avatar-circle">
                {{ patient.name.slice(0, 1) }}
              </div>
              <div class="profile-details">
                <div class="name-row">
                  <h3 class="patient-name">{{ patient.name }}</h3>
                  <el-tag size="small" type="info" effect="plain" class="gender-tag">
                    {{ patient.gender === "M" ? "男" : patient.gender === "F" ? "女" : patient.gender }}
                  </el-tag>
                  <span class="pseudo-id">伪匿名编号: {{ patient.patientPseudoId }}</span>
                </div>
                <div class="info-row">
                  <span class="info-item"><strong>病历号:</strong> {{ patient.patientNo }}</span>
                  <span class="info-item"><strong>出生日期:</strong> {{ patient.birthDate }}</span>
                  <span class="info-item"><strong>联系电话:</strong> {{ patient.phoneMasked }}</span>
                </div>
              </div>
            </div>

            <div v-if="Object.keys(baselineData).length > 0" class="baseline-badges">
              <el-tag
                v-for="(val, key) in baselineData"
                :key="key"
                size="small"
                type="info"
                effect="plain"
                class="baseline-badge"
              >
                {{ key }}: {{ val }}
              </el-tag>
            </div>
          </div>
        </el-card>

        <!-- Grid: Left Charts & Right Interventions -->
        <div class="layout-grid">
          <!-- Left: Metric Trend Chart & Quick Record -->
          <div class="left-column">
            <!-- Metric Trend Chart Component -->
            <MetricTrendChart
              :records="metricRecords"
              :normal-min="3.9"
              :normal-max="6.1"
              metric-name="空腹血糖监测趋势 (FBG)"
              unit="mmol/L"
            />

            <!-- Quick Metric Recording -->
            <el-card class="quick-metric-card" shadow="never">
              <template #header>
                <h4 class="card-subtitle">录入门诊即时指标 (Direct Ingestion)</h4>
              </template>
              <div class="metric-form-row">
                <el-input
                  v-model="newMetricCode"
                  size="small"
                  placeholder="代码 (如 fbg)"
                  style="max-width: 120px;"
                />
                <el-input
                  v-model="newMetricValue"
                  type="number"
                  step="any"
                  size="small"
                  placeholder="数值"
                />
                <el-input
                  v-model="newMetricUnit"
                  size="small"
                  placeholder="单位 (如 mmol/L)"
                  style="max-width: 110px;"
                />
                <el-button
                  type="primary"
                  size="small"
                  class="btn-record-metric"
                  :icon="Plus"
                  :disabled="newMetricValue === ''"
                  @click="handleAddMetric"
                >
                  保存指标
                </el-button>
              </div>
            </el-card>
          </div>

          <!-- Right: AI Intervention Drafts & Approvals -->
          <div class="right-column">
            <el-card class="interventions-card" shadow="never">
              <template #header>
                <div class="interventions-header">
                  <div class="header-left-inner">
                    <el-tag color="#ede9fe" style="color: #7c3aed; border: none;" class="drafts-badge">AI 建议</el-tag>
                    <h4 class="card-title">待审核干预方案草案 ({{ interventions.length }})</h4>
                  </div>
                </div>
              </template>

              <div v-if="interventions.length === 0" class="empty-drafts">
                当前患者无待审核的临床干预草案
              </div>

              <div v-else class="draft-list">
                <div
                  v-for="draft in interventions"
                  :key="draft.id"
                  class="draft-item"
                  :class="'draft-' + draft.status.toLowerCase()"
                >
                  <div class="draft-top">
                    <el-tag size="small" type="info" effect="plain">{{ draft.draftType }}</el-tag>
                    <el-tag
                      size="small"
                      :type="draft.status === 'APPROVED' ? 'success' : draft.status === 'REJECTED' ? 'danger' : 'warning'"
                      effect="dark"
                      class="status-pill"
                    >
                      {{ draft.status }}
                    </el-tag>
                  </div>

                  <h5 class="draft-title">{{ parseDraftContent(draft.contentJson).title }}</h5>
                  <p class="draft-text">{{ parseDraftContent(draft.contentJson).text }}</p>

                  <!-- Citations badges -->
                  <div v-if="parseCitations(draft.citationsJson).length > 0" class="draft-citations">
                    <span class="citations-label">引证指南:</span>
                    <el-tag
                      v-for="(cite, cIdx) in parseCitations(draft.citationsJson)"
                      :key="cIdx"
                      size="small"
                      type="primary"
                      effect="plain"
                      class="cite-badge"
                    >
                      {{ cite }}
                    </el-tag>
                  </div>

                  <!-- Review Actions -->
                  <div v-if="draft.status === 'DRAFT' || draft.status === 'PENDING'" class="draft-actions">
                    <el-button
                      type="danger"
                      plain
                      size="small"
                      class="btn-reject"
                      :icon="CircleClose"
                      :data-testid="`reject-intervention-${draft.id}`"
                      @click="handleReviewIntervention(draft.id, false)"
                    >
                      拒绝 / 驳回
                    </el-button>
                    <el-button
                      type="success"
                      size="small"
                      class="btn-approve"
                      :icon="CircleCheck"
                      :data-testid="`approve-intervention-${draft.id}`"
                      @click="handleReviewIntervention(draft.id, true)"
                    >
                      批准下发干预
                    </el-button>
                  </div>
                </div>
              </div>
            </el-card>
          </div>
        </div>
      </div>
    </div>

    <!-- Copilot Drawer Component -->
    <CopilotDrawer
      v-model:visible="copilotVisible"
      :patient-id="patientId"
      :disease-code="activeDiseaseCode"
      :patient-context="{
        name: patient?.name,
        patientNo: patient?.patientNo,
        baseline: baselineData,
      }"
      @close="copilotVisible = false"
    />
  </div>
</template>

<style scoped>
.patient-360-view {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.page-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.header-left {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.back-link {
  font-size: 13px;
  color: var(--primary);
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.page-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--text);
  margin: 0;
}

.view-content {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

/* Profile Card */
.profile-card {
  border-radius: var(--radius-md);
}

.profile-wrapper {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
}

.profile-main {
  display: flex;
  align-items: center;
  gap: 16px;
}

.avatar-circle {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  background: var(--primary-light);
  color: var(--primary);
  font-size: 22px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.profile-details {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.name-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.patient-name {
  font-size: 18px;
  font-weight: 700;
  color: var(--text);
  margin: 0;
}

.pseudo-id {
  font-size: 12px;
  color: var(--text-muted);
}

.info-row {
  display: flex;
  gap: 16px;
  font-size: 13px;
  color: var(--text-muted);
}

.baseline-badges {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

/* Layout Grid */
.layout-grid {
  display: grid;
  grid-template-columns: 1.2fr 1fr;
  gap: 20px;
}

@media (max-width: 1024px) {
  .layout-grid {
    grid-template-columns: 1fr;
  }
}

.left-column {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.quick-metric-card {
  border-radius: var(--radius-md);
}

.card-subtitle {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
  margin: 0;
}

.metric-form-row {
  display: flex;
  gap: 8px;
}

/* Interventions Card */
.interventions-card {
  border-radius: var(--radius-md);
}

.interventions-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.header-left-inner {
  display: flex;
  align-items: center;
  gap: 8px;
}

.card-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text);
  margin: 0;
}

.empty-drafts {
  padding: 30px;
  text-align: center;
  color: var(--text-muted);
  font-size: 13px;
  background: var(--bg);
  border-radius: var(--radius-sm);
  border: 1px dashed var(--border);
}

.draft-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.draft-item {
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: 14px;
  background: #fafafa;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.draft-item.draft-approved {
  border-left: 3px solid var(--success);
}

.draft-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.draft-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text);
  margin: 0;
}

.draft-text {
  font-size: 13px;
  color: var(--text);
  line-height: 1.5;
}

.draft-citations {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}

.citations-label {
  color: var(--text-muted);
}

.draft-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 6px;
  padding-top: 10px;
  border-top: 1px dashed var(--border);
}
</style>
