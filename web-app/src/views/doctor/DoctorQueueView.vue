<script setup lang="ts">
import { ref, onMounted, reactive } from "vue";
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
  } finally {
    loading.value = false;
  }
}

async function handleConfirmEnrollment(candidateId: number) {
  try {
    await clinicalApi.confirmEnrollment(candidateId, { customTargetsJson: "{}" });
    candidates.value = candidates.value.filter((c) => c.id !== candidateId);
  } catch (err: any) {
    alert("确认入组失败: " + (err.message || "未知错误"));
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
  } catch (err: any) {
    alert("审核通过失败: " + (err.message || "未知错误"));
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
      <button type="button" class="refresh-btn" @click="loadData">
        刷新数据
      </button>
    </div>

    <div v-if="loading" class="state-banner loading">
      正在加载工作台队列数据...
    </div>

    <div v-else-if="errorMessage" class="state-banner error">
      {{ errorMessage }}
    </div>

    <div v-else class="queue-grid">
      <!-- Section 1: Pending Alerts -->
      <section class="queue-card alerts-section">
        <div class="card-header">
          <div class="header-left">
            <span class="section-badge danger-badge">危急预警</span>
            <h3>待处置预警中心 ({{ alerts.length }})</h3>
          </div>
        </div>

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
              <span
                class="severity-badge"
                :class="'severity-' + alert.severity.toLowerCase()"
              >
                {{ alert.severity }}
              </span>
              <span class="rule-code">{{ alert.ruleCode }}</span>
              <span class="patient-tag">患者 ID: {{ alert.patientId }}</span>
            </div>
            <p class="alert-message">{{ alert.message }}</p>
            <div class="alert-footer">
              <router-link
                :to="`/doctor/patients/${alert.patientId}`"
                class="action-link"
              >
                查看患者 360 &rarr;
              </router-link>
            </div>
          </div>
        </div>
      </section>

      <!-- Section 2: Screening Candidates -->
      <section class="queue-card candidates-section">
        <div class="card-header">
          <div class="header-left">
            <span class="section-badge warning-badge">智能初筛</span>
            <h3>专病筛查待入组患者 ({{ candidates.length }})</h3>
          </div>
        </div>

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
              <button
                type="button"
                class="btn-confirm-enroll"
                :data-testid="`confirm-enrollment-${cand.id}`"
                @click="handleConfirmEnrollment(cand.id)"
              >
                确认入组
              </button>
            </div>
          </div>
        </div>
      </section>

      <!-- Section 3: AI Data Enrichment Review Pool -->
      <section class="queue-card reviews-section">
        <div class="card-header">
          <div class="header-left">
            <span class="section-badge ai-badge">AI 治理</span>
            <h3>非结构化数据富化审核池 ({{ reviews.length }})</h3>
          </div>
        </div>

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
                <span class="disease-tag">{{ item.diseaseCode }}</span>
                <span class="patient-id">患者 ID: {{ item.patientId }}</span>
                <span class="confidence-tag">
                  置信度: {{ (item.confidence * 100).toFixed(0) }}%
                </span>
              </div>
              <div class="tag-chips">
                <span
                  v-for="(tag, tIdx) in parseTags(item.inferredTagsJson)"
                  :key="tIdx"
                  class="tag-chip"
                >
                  {{ tag }}
                </span>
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
                <input
                  v-model="reviewForms[item.id].metricCode"
                  type="text"
                  class="form-input"
                  placeholder="如 sbp / fbg"
                />
              </div>
              <div class="input-group">
                <label>确认数值</label>
                <input
                  v-model="reviewForms[item.id].confirmedValue"
                  type="number"
                  step="any"
                  class="form-input"
                />
              </div>
              <div class="input-group">
                <label>单位</label>
                <input
                  v-model="reviewForms[item.id].unit"
                  type="text"
                  class="form-input"
                  placeholder="如 mmHg / mmol/L"
                />
              </div>
              <div class="form-actions">
                <button
                  type="button"
                  class="btn-approve-review"
                  :data-testid="`approve-review-${item.id}`"
                  @click="handleApproveReview(item)"
                >
                  审核通过
                </button>
              </div>
            </div>
          </div>
        </div>
      </section>

      <!-- Section 4: Patient Queue Table -->
      <section class="queue-card patients-section">
        <div class="card-header">
          <div class="header-left">
            <span class="section-badge primary-badge">随访队列</span>
            <h3>专病患者全景队列 ({{ patients.length }})</h3>
          </div>
        </div>

        <div v-if="patients.length === 0" class="empty-state">
          暂无在管患者
        </div>

        <div v-else class="table-container">
          <table class="patient-table">
            <thead>
              <tr>
                <th>病历号</th>
                <th>姓名</th>
                <th>性别</th>
                <th>出生日期</th>
                <th>联系电话</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="p in patients" :key="p.id">
                <td class="patient-no">{{ p.patientNo }}</td>
                <td class="patient-name">{{ p.name }}</td>
                <td>{{ p.gender === "M" ? "男" : p.gender === "F" ? "女" : p.gender }}</td>
                <td>{{ p.birthDate }}</td>
                <td class="phone-masked">{{ p.phoneMasked }}</td>
                <td>
                  <router-link
                    :to="`/doctor/patients/${p.id}`"
                    class="btn-view-360"
                  >
                    360 全景视图
                  </router-link>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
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

.refresh-btn {
  background: var(--surface);
  border: 1px solid var(--border);
  padding: 8px 16px;
  border-radius: var(--radius-sm);
  font-size: 13px;
  font-weight: 500;
  color: var(--text);
}

.refresh-btn:hover {
  background: var(--surface-hover);
  border-color: var(--primary);
  color: var(--primary);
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
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  padding: 20px;
  box-shadow: var(--shadow-sm);
  display: flex;
  flex-direction: column;
  gap: 16px;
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
}

.section-badge {
  font-size: 11px;
  font-weight: 600;
  padding: 3px 8px;
  border-radius: 4px;
}

.danger-badge {
  background: var(--danger-light);
  color: var(--danger);
}

.warning-badge {
  background: #fef3c7;
  color: #d97706;
}

.ai-badge {
  background: #ede9fe;
  color: #7c3aed;
}

.primary-badge {
  background: var(--primary-light);
  color: var(--primary);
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

.severity-badge {
  font-size: 10px;
  font-weight: 700;
  padding: 2px 6px;
  border-radius: 3px;
}

.severity-critical {
  background: var(--danger);
  color: #ffffff;
}

.severity-warning {
  background: #f59e0b;
  color: #ffffff;
}

.rule-code {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-muted);
}

.patient-tag {
  font-size: 11px;
  color: var(--text-muted);
  background: var(--bg);
  padding: 1px 6px;
  border-radius: 3px;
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

.btn-confirm-enroll {
  background: var(--primary);
  color: #ffffff;
  padding: 6px 14px;
  border-radius: var(--radius-sm);
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
}

.btn-confirm-enroll:hover {
  background: var(--primary-hover);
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

.disease-tag {
  background: #ede9fe;
  color: #6d28d9;
  font-size: 11px;
  font-weight: 600;
  padding: 2px 6px;
  border-radius: 4px;
}

.patient-id {
  font-size: 12px;
  color: var(--text-muted);
}

.confidence-tag {
  font-size: 11px;
  background: var(--success-light);
  color: var(--success);
  padding: 2px 6px;
  border-radius: 4px;
  font-weight: 600;
}

.tag-chips {
  display: flex;
  gap: 6px;
}

.tag-chip {
  font-size: 11px;
  background: #f1f5f9;
  color: var(--text);
  padding: 2px 6px;
  border-radius: 4px;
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

.form-input {
  padding: 6px 8px;
  font-size: 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
}

.form-actions {
  display: flex;
  align-items: center;
}

.btn-approve-review {
  background: var(--success);
  color: #ffffff;
  padding: 6px 14px;
  border-radius: var(--radius-sm);
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
  height: 31px;
}

.btn-approve-review:hover {
  background: #059669;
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
