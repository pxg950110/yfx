<script setup lang="ts">
import { ref, onMounted, reactive } from "vue";
import { ElMessage } from "element-plus";
import { Refresh, ArrowRight } from "@element-plus/icons-vue";
import {
  clinicalApi,
  type AlertEventResponse,
  type PatientProfileResponse,
  type PatientEnrollmentResponse,
  type EnrichmentReviewItemResponse,
} from "@/api/clinical";
import { useAuthStore } from "@/stores/auth";

const auth = useAuthStore();

const loading = ref(true);
const errorMessage = ref("");

const alerts = ref<AlertEventResponse[]>([]);
const patients = ref<PatientProfileResponse[]>([]);
const candidates = ref<PatientEnrollmentResponse[]>([]);
const reviews = ref<EnrichmentReviewItemResponse[]>([]);

interface ReviewFormState {
  confirmedValue: number | string;
  metricCode: string;
  unit: string;
}
const reviewForms = reactive<Record<number, ReviewFormState>>({});

async function loadData() {
  loading.value = true;
  errorMessage.value = "";
  try {
    const [alertsData, patientsData, candidatesData, reviewsData] = await Promise.all([
      clinicalApi.listPendingAlerts(),
      clinicalApi.listPatients(),
      clinicalApi.listCandidates(),
      clinicalApi.listPendingReviews(),
    ]);

    alerts.value = alertsData || [];
    patients.value = patientsData || [];
    candidates.value = candidatesData || [];
    reviews.value = reviewsData || [];

    // Initialize review forms
    reviews.value.forEach((item) => {
      let payload: Record<string, any> = {};
      try {
        payload = JSON.parse(item.proposedPayloadJson || "{}");
      } catch {
        payload = {};
      }
      reviewForms[item.id] = {
        confirmedValue: payload.value ?? 0,
        metricCode: payload.metricCode ?? "",
        unit: payload.unit ?? "",
      };
    });
  } catch (err: any) {
    errorMessage.value = err.message || "加载队列数据失败";
    ElMessage.error(errorMessage.value);
  } finally {
    loading.value = false;
  }
}

async function handleConfirmEnrollment(candidateId: number) {
  try {
    await clinicalApi.confirmEnrollment(candidateId, { customTargetsJson: "{}" });
    candidates.value = candidates.value.filter((c) => c.id !== candidateId);
    ElMessage.success("患者入组确认成功");
  } catch (err: any) {
    ElMessage.error("确认入组失败: " + (err.message || "未知错误"));
  }
}

async function handleApproveReview(item: EnrichmentReviewItemResponse) {
  const form = reviewForms[item.id] || {
    confirmedValue: 0,
    metricCode: "",
    unit: "",
  };

  try {
    await clinicalApi.approveReview(item.id, {
      reviewerId: auth.actorId || "DOC-1",
      confirmedValue: Number(form.confirmedValue),
      metricCode: form.metricCode,
      unit: form.unit,
    });
    reviews.value = reviews.value.filter((r) => r.id !== item.id);
    ElMessage.success("数据治理提取审核通过");
  } catch (err: any) {
    ElMessage.error("审核通过失败: " + (err.message || "未知错误"));
  }
}

function parseTags(tagsJson: string): string[] {
  try {
    const parsed = JSON.parse(tagsJson);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

onMounted(() => {
  loadData();
});
</script>

<template>
  <div class="doctor-queue-view">
    <!-- View Header -->
    <div class="view-header">
      <div>
        <h2 class="view-title">医生工作台 — 患者队列与审核</h2>
        <p class="view-subtitle">实时危急预警、筛查待入组患者、全病程队列及 AI 数据治理审核池</p>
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

    <div v-loading="loading" class="queue-grid">
      <!-- Section 1: Pending Alerts -->
      <el-card class="queue-card alerts-section" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <el-tag type="danger" effect="dark" class="section-badge">危急预警</el-tag>
              <h3>待处置预警中心 ({{ alerts.length }})</h3>
            </div>
          </div>
        </template>

        <div v-if="alerts.length === 0" class="empty-state">
          暂无待处置临床预警
        </div>

        <div v-else class="alert-list">
          <div
            v-for="alert in alerts"
            :key="alert.id"
            class="alert-item"
            :class="{ 'alert-critical': alert.severity === 'CRITICAL' }"
          >
            <div class="alert-top">
              <el-tag
                :type="alert.severity === 'CRITICAL' ? 'danger' : 'warning'"
                effect="dark"
                size="small"
                class="severity-badge"
              >
                {{ alert.severity }}
              </el-tag>
              <span class="rule-code">{{ alert.ruleCode }}</span>
              <el-tag size="small" type="info" effect="plain" class="patient-tag">
                患者 ID: {{ alert.patientId }}
              </el-tag>
            </div>
            <p class="alert-message">{{ alert.message }}</p>
            <div class="alert-footer">
              <router-link
                :to="`/doctor/patients/${alert.patientId}`"
                class="action-link"
              >
                查看患者 360 <el-icon><ArrowRight /></el-icon>
              </router-link>
            </div>
          </div>
        </div>
      </el-card>

      <!-- Section 2: Screening Candidates -->
      <el-card class="queue-card candidates-section" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <el-tag type="warning" effect="dark" class="section-badge">智能初筛</el-tag>
              <h3>专病筛查待入组患者 ({{ candidates.length }})</h3>
            </div>
          </div>
        </template>

        <div v-if="candidates.length === 0" class="empty-state">
          暂无初筛候选患者
        </div>

        <div v-else class="candidate-list">
          <div
            v-for="cand in candidates"
            :key="cand.id"
            class="candidate-item"
          >
            <div class="cand-info">
              <div class="cand-patient">患者 ID: {{ cand.patientId }} (病种 {{ cand.diseaseId }})</div>
              <div class="cand-reason">{{ cand.screeningReason }}</div>
            </div>
            <div class="cand-actions">
              <el-button
                type="primary"
                size="small"
                class="btn-confirm-enroll"
                :data-testid="`confirm-enrollment-${cand.id}`"
                @click="handleConfirmEnrollment(cand.id)"
              >
                确认入组
              </el-button>
            </div>
          </div>
        </div>
      </el-card>

      <!-- Section 3: AI Data Enrichment Review Pool -->
      <el-card class="queue-card reviews-section" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <el-tag color="#ede9fe" style="color: #7c3aed; border: none;" class="section-badge">AI 治理</el-tag>
              <h3>非结构化数据富化审核池 ({{ reviews.length }})</h3>
            </div>
          </div>
        </template>

        <div v-if="reviews.length === 0" class="empty-state">
          所有提取事件已完成专家复核
        </div>

        <div v-else class="review-list">
          <div
            v-for="item in reviews"
            :key="item.id"
            class="review-item"
          >
            <div class="review-header">
              <div class="review-meta">
                <el-tag size="small" type="primary" effect="plain">{{ item.diseaseCode }}</el-tag>
                <span class="patient-id">患者 ID: {{ item.patientId }}</span>
                <el-tag size="small" type="success" effect="plain">
                  置信度: {{ (item.confidence * 100).toFixed(0) }}%
                </el-tag>
              </div>
              <div class="tag-chips">
                <el-tag
                  v-for="(tag, tIdx) in parseTags(item.inferredTagsJson)"
                  :key="tIdx"
                  size="small"
                  type="info"
                  class="tag-chip"
                >
                  {{ tag }}
                </el-tag>
              </div>
            </div>

            <div class="evidence-box">
              <span class="evidence-label">证据原文摘要:</span>
              <span class="evidence-text">{{ item.evidenceExcerpt }}</span>
            </div>

            <!-- Editable fields for decision -->
            <div v-if="reviewForms[item.id]" class="review-form-row">
              <div class="input-group">
                <label>指标代码</label>
                <el-input
                  v-model="reviewForms[item.id].metricCode"
                  size="small"
                  placeholder="如 sbp / fbg"
                />
              </div>
              <div class="input-group">
                <label>确认数值</label>
                <el-input
                  v-model="reviewForms[item.id].confirmedValue"
                  type="number"
                  step="any"
                  size="small"
                />
              </div>
              <div class="input-group">
                <label>单位</label>
                <el-input
                  v-model="reviewForms[item.id].unit"
                  size="small"
                  placeholder="如 mmHg / mmol/L"
                />
              </div>
              <div class="form-actions">
                <el-button
                  type="success"
                  size="small"
                  class="btn-approve-review"
                  :data-testid="`approve-review-${item.id}`"
                  @click="handleApproveReview(item)"
                >
                  审核通过
                </el-button>
              </div>
            </div>
          </div>
        </div>
      </el-card>

      <!-- Section 4: Patient Queue Table -->
      <el-card class="queue-card patients-section" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <el-tag type="primary" effect="plain" class="section-badge">随访队列</el-tag>
              <h3>专病患者全景队列 ({{ patients.length }})</h3>
            </div>
          </div>
        </template>

        <div v-if="patients.length === 0" class="empty-state">
          暂无在管患者
        </div>

        <div v-else class="table-container">
          <el-table :data="patients" class="patient-table" stripe style="width: 100%">
            <el-table-column prop="patientNo" label="病历号" width="140">
              <template #default="{ row }">
                <span class="patient-no">{{ row.patientNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="name" label="姓名" width="120">
              <template #default="{ row }">
                <span class="patient-name">{{ row.name }}</span>
              </template>
            </el-table-column>
            <el-table-column label="性别" width="80">
              <template #default="{ row }">
                <span>{{ row.gender === "M" ? "男" : row.gender === "F" ? "女" : row.gender }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="birthDate" label="出生日期" width="140" />
            <el-table-column prop="phoneMasked" label="联系电话" width="150">
              <template #default="{ row }">
                <span class="phone-masked">{{ row.phoneMasked }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" min-width="140">
              <template #default="{ row }">
                <router-link
                  :to="`/doctor/patients/${row.id}`"
                  class="btn-view-360"
                >
                  360 全景视图
                </router-link>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-card>
    </div>
  </div>
</template>

<style scoped>
.doctor-queue-view {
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

.queue-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
}

@media (max-width: 1024px) {
  .queue-grid {
    grid-template-columns: 1fr;
  }
}

.queue-card {
  border-radius: var(--radius-md);
  display: flex;
  flex-direction: column;
}

.patients-section {
  grid-column: 1 / -1;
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
  font-size: 16px;
  font-weight: 600;
  color: var(--text);
  margin: 0;
}

.section-badge {
  font-size: 11px;
  font-weight: 600;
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

/* Alert List */
.alert-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.alert-item {
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  background: var(--surface);
}

.alert-item.alert-critical {
  border-left: 4px solid var(--danger);
  background: #fffafa;
}

.alert-top {
  display: flex;
  align-items: center;
  gap: 8px;
}

.rule-code {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-muted);
}

.alert-message {
  font-size: 13px;
  color: var(--text);
  font-weight: 500;
}

.alert-footer {
  display: flex;
  justify-content: flex-end;
}

.action-link {
  font-size: 12px;
  color: var(--primary);
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

/* Candidate List */
.candidate-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.candidate-item {
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: 12px 14px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

.cand-patient {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
}

.cand-reason {
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 2px;
}

/* AI Review List */
.review-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.review-item {
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  background: #fafafa;
}

.review-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.review-meta {
  display: flex;
  align-items: center;
  gap: 8px;
}

.patient-id {
  font-size: 12px;
  color: var(--text-muted);
}

.tag-chips {
  display: flex;
  gap: 6px;
}

.evidence-box {
  background: #ffffff;
  border: 1px solid var(--border);
  border-radius: 4px;
  padding: 8px 12px;
  font-size: 12px;
  display: flex;
  gap: 6px;
}

.evidence-label {
  color: var(--text-muted);
  white-space: nowrap;
}

.evidence-text {
  color: var(--text);
}

.review-form-row {
  display: flex;
  align-items: flex-end;
  gap: 10px;
  flex-wrap: wrap;
  background: #ffffff;
  padding: 10px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border);
}

.input-group {
  display: flex;
  flex-direction: column;
  gap: 4px;
  flex: 1;
  min-width: 90px;
}

.input-group label {
  font-size: 11px;
  color: var(--text-muted);
  font-weight: 500;
}

.form-actions {
  display: flex;
  align-items: center;
}

/* Patient Queue Table */
.table-container {
  overflow-x: auto;
}

.patient-table {
  width: 100%;
  border-collapse: collapse;
  text-align: left;
  font-size: 13px;
}

.patient-table th {
  background: var(--bg);
  padding: 10px 12px;
  color: var(--text-muted);
  font-weight: 600;
  border-bottom: 1px solid var(--border);
}

.patient-table td {
  padding: 12px;
  border-bottom: 1px solid var(--border);
}

.patient-no {
  font-family: monospace;
  font-weight: 600;
  color: var(--primary);
}

.patient-name {
  font-weight: 600;
}

.phone-masked {
  color: var(--text-muted);
}

.btn-view-360 {
  display: inline-block;
  background: var(--primary-light);
  color: var(--primary);
  padding: 4px 10px;
  border-radius: 4px;
  font-size: 12px;
  font-weight: 500;
}

.btn-view-360:hover {
  background: var(--primary);
  color: #ffffff;
}
</style>
