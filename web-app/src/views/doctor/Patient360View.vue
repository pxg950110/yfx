<script setup lang="ts">
import { ref, computed, onMounted, getCurrentInstance } from "vue";
import { useRoute } from "vue-router";
import {
  clinicalApi,
  type PatientProfileResponse,
  type InterventionDraftResponse,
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

async function loadPatientData() {
  loading.value = true;
  errorMessage.value = "";
  try {
    const idNum = parseInt(patientId.value, 10);
    const [patientList, draftList] = await Promise.all([
      clinicalApi.listPatients(),
      clinicalApi.listInterventions(idNum, "DOCTOR", auth.actorId || "DOC-1"),
    ]);

    patient.value = patientList.find((p) => p.id === idNum) || patientList[0] || null;
    interventions.value = draftList || [];
  } catch (err: any) {
    errorMessage.value = err.message || "加载患者 360 视图失败";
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
  } catch (err: any) {
    alert(`审核${approved ? "通过" : "拒绝"}失败: ` + (err.message || "未知错误"));
  }
}

async function handleAddMetric() {
  if (newMetricValue.value === "" || isNaN(Number(newMetricValue.value))) return;
  const num = Number(newMetricValue.value);
  try {
    const now = new Date().toISOString();
    await clinicalApi.recordDirectMetric({
      patientId: parseInt(patientId.value, 10),
      diseaseCode: "T2DM",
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
  } catch (err: any) {
    alert("录入指标失败: " + (err.message || "未知错误"));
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
        <router-link to="/doctor/queue" class="back-link">&larr; 返回患者队列</router-link>
        <h2 class="page-title">患者 360 度临床全景视图</h2>
      </div>

      <div class="header-actions">
        <button
          type="button"
          data-testid="toggle-copilot"
          class="btn-copilot"
          @click="copilotVisible = !copilotVisible"
        >
          <span class="sparkle">✦</span>
          <span>AI 决策 Copilot</span>
        </button>
      </div>
    </div>

    <div v-if="loading" class="state-banner loading">
      正在加载患者全景画像与健康档案...
    </div>

    <div v-else-if="errorMessage" class="state-banner error">
      {{ errorMessage }}
    </div>

    <div v-else-if="patient" class="view-content">
      <!-- Patient Profile Hero Card -->
      <section class="profile-card">
        <div class="profile-main">
          <div class="avatar-circle">
            {{ patient.name.slice(0, 1) }}
          </div>
          <div class="profile-details">
            <div class="name-row">
              <h3 class="patient-name">{{ patient.name }}</h3>
              <span class="gender-tag">{{ patient.gender === "M" ? "男" : patient.gender === "F" ? "女" : patient.gender }}</span>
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
          <span v-for="(val, key) in baselineData" :key="key" class="baseline-badge">
            {{ key }}: {{ val }}
          </span>
        </div>
      </section>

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
          <div class="quick-metric-card">
            <h4 class="card-subtitle">录入门诊即时指标 (Direct Ingestion)</h4>
            <div class="metric-form-row">
              <input
                v-model="newMetricCode"
                type="text"
                class="form-input"
                placeholder="指标代码 (如 fbg)"
                style="max-width: 110px;"
              />
              <input
                v-model="newMetricValue"
                type="number"
                step="any"
                class="form-input"
                placeholder="数值"
              />
              <input
                v-model="newMetricUnit"
                type="text"
                class="form-input"
                placeholder="单位 (如 mmol/L)"
                style="max-width: 100px;"
              />
              <button
                type="button"
                class="btn-record-metric"
                :disabled="newMetricValue === ''"
                @click="handleAddMetric"
              >
                保存指标
              </button>
            </div>
          </div>
        </div>

        <!-- Right: AI Intervention Drafts & Approvals -->
        <div class="right-column">
          <div class="interventions-card">
            <div class="interventions-header">
              <div class="header-left">
                <span class="drafts-badge">AI 建议</span>
                <h4 class="card-title">待审核干预方案草案 ({{ interventions.length }})</h4>
              </div>
            </div>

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
                  <span class="draft-type-tag">{{ draft.draftType }}</span>
                  <span class="status-pill" :class="draft.status.toLowerCase()">
                    {{ draft.status }}
                  </span>
                </div>

                <h5 class="draft-title">{{ parseDraftContent(draft.contentJson).title }}</h5>
                <p class="draft-text">{{ parseDraftContent(draft.contentJson).text }}</p>

                <!-- Citations badges -->
                <div v-if="parseCitations(draft.citationsJson).length > 0" class="draft-citations">
                  <span class="citations-label">引证指南:</span>
                  <span
                    v-for="(cite, cIdx) in parseCitations(draft.citationsJson)"
                    :key="cIdx"
                    class="cite-badge"
                  >
                    {{ cite }}
                  </span>
                </div>

                <!-- Review Actions -->
                <div v-if="draft.status === 'DRAFT' || draft.status === 'PENDING'" class="draft-actions">
                  <button
                    type="button"
                    class="btn-reject"
                    :data-testid="`reject-intervention-${draft.id}`"
                    @click="handleReviewIntervention(draft.id, false)"
                  >
                    拒绝 / 驳回
                  </button>
                  <button
                    type="button"
                    class="btn-approve"
                    :data-testid="`approve-intervention-${draft.id}`"
                    @click="handleReviewIntervention(draft.id, true)"
                  >
                    批准下发干预
                  </button>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- Copilot Drawer Component -->
    <CopilotDrawer
      v-model:visible="copilotVisible"
      :patient-id="patientId"
      disease-code="T2DM"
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
}

.page-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--text);
}

.btn-copilot {
  background: linear-gradient(135deg, #0284c7 0%, #6366f1 100%);
  color: #ffffff;
  padding: 8px 18px;
  border-radius: var(--radius-sm);
  font-size: 13px;
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 8px;
  box-shadow: 0 2px 6px rgba(2, 132, 199, 0.3);
}

.btn-copilot:hover {
  opacity: 0.95;
  transform: translateY(-1px);
}

.sparkle {
  font-size: 16px;
}

.state-banner {
  padding: 16px;
  border-radius: var(--radius-sm);
  font-size: 14px;
}

.state-banner.loading {
  background: var(--primary-light);
  color: var(--primary-hover);
}

.state-banner.error {
  background: var(--danger-light);
  color: var(--danger);
}

.view-content {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

/* Profile Card */
.profile-card {
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  padding: 20px;
  box-shadow: var(--shadow-sm);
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
}

.gender-tag {
  background: var(--bg);
  padding: 1px 8px;
  border-radius: 4px;
  font-size: 12px;
  color: var(--text-muted);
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

.baseline-badge {
  background: var(--bg);
  border: 1px solid var(--border);
  padding: 4px 10px;
  border-radius: 6px;
  font-size: 12px;
  color: var(--text);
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
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.card-subtitle {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
}

.metric-form-row {
  display: flex;
  gap: 8px;
}

.form-input {
  flex: 1;
  padding: 6px 10px;
  font-size: 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
}

.btn-record-metric {
  background: var(--primary);
  color: #ffffff;
  padding: 6px 14px;
  font-size: 12px;
  font-weight: 500;
  border-radius: var(--radius-sm);
  white-space: nowrap;
}

.btn-record-metric:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

/* Interventions Card */
.interventions-card {
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  padding: 20px;
  box-shadow: var(--shadow-sm);
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.interventions-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.drafts-badge {
  background: #ede9fe;
  color: #7c3aed;
  font-size: 11px;
  font-weight: 600;
  padding: 2px 6px;
  border-radius: 4px;
}

.card-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text);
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

.draft-type-tag {
  font-size: 11px;
  font-weight: 600;
  color: var(--text-muted);
  background: var(--bg);
  padding: 2px 6px;
  border-radius: 3px;
}

.status-pill {
  font-size: 10px;
  font-weight: 600;
  padding: 2px 6px;
  border-radius: 4px;
}

.status-pill.draft,
.status-pill.pending {
  background: #fef3c7;
  color: #b45309;
}

.status-pill.approved {
  background: var(--success-light);
  color: var(--success);
}

.status-pill.rejected {
  background: var(--danger-light);
  color: var(--danger);
}

.draft-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text);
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

.cite-badge {
  background: var(--primary-light);
  color: var(--primary);
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 11px;
  font-weight: 500;
}

.draft-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 6px;
  padding-top: 10px;
  border-top: 1px dashed var(--border);
}

.btn-reject {
  background: transparent;
  color: var(--danger);
  border: 1px solid var(--danger);
  padding: 6px 12px;
  border-radius: var(--radius-sm);
  font-size: 12px;
  font-weight: 500;
}

.btn-reject:hover {
  background: var(--danger-light);
}

.btn-approve {
  background: var(--success);
  color: #ffffff;
  padding: 6px 14px;
  border-radius: var(--radius-sm);
  font-size: 12px;
  font-weight: 500;
}

.btn-approve:hover {
  background: #059669;
}
</style>
