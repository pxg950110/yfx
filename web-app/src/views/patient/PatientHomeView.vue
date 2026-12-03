<script setup lang="ts">
import { ref, computed, onMounted } from "vue";
import { useRouter } from "vue-router";
import { ElMessage } from "element-plus";
import {
  Calendar,
  DocumentChecked,
  ChatDotRound,
  TrendCharts,
  Right,
  CircleCheck,
} from "@element-plus/icons-vue";
import {
  clinicalApi,
  type InterventionDraftResponse,
  type MetricRecordResponse,
  type PatientEnrollmentResponse,
  type DiseaseTemplateResponse,
} from "@/api/clinical";
import { useAuthStore } from "@/stores/auth";

const auth = useAuthStore();
const router = useRouter();

const patientId = computed(() => {
  const raw = auth.actorId;
  const num = parseInt(raw, 10);
  return isNaN(num) || num <= 0 ? 7 : num;
});

const loadingInterventions = ref(true);
const interventions = ref<InterventionDraftResponse[]>([]);

// 快速指标打卡表单
const quickMetricCode = ref("fasting_glucose");
const quickMetricValue = ref<number | string>("");
const submittingQuickMetric = ref(false);

interface MetricOption {
  code: string;
  label: string;
  unit: string;
  diseaseCode: string;
}

const metricOptions: MetricOption[] = [
  { code: "fasting_glucose", label: "空腹血糖", unit: "mmol/L", diseaseCode: "T2DM" },
  { code: "postprandial_glucose", label: "餐后2h血糖", unit: "mmol/L", diseaseCode: "T2DM" },
  { code: "sbp", label: "收缩压 (高压)", unit: "mmHg", diseaseCode: "HTN" },
  { code: "dbp", label: "舒张压 (低压)", unit: "mmHg", diseaseCode: "HTN" },
  { code: "hba1c", label: "糖化血红蛋白", unit: "%", diseaseCode: "T2DM" },
  { code: "heart_rate", label: "静息心率", unit: "bpm", diseaseCode: "HTN" },
  { code: "egfr", label: "eGFR (肾小球滤过率)", unit: "mL/min/1.73m²", diseaseCode: "CKD" },
  { code: "uacr", label: "UACR (尿微量白蛋白/肌酐比值)", unit: "mg/g", diseaseCode: "CKD" },
];

const currentMetricOption = computed(() => {
  return metricOptions.find((m) => m.code === quickMetricCode.value) || metricOptions[0];
});

// 近期打卡记录列表
interface RecentMetricItem {
  id: number | string;
  metricLabel: string;
  value: number;
  unit: string;
  measuredAt: string;
}

const recentMetrics = ref<RecentMetricItem[]>([
  {
    id: 1,
    metricLabel: "空腹血糖",
    value: 6.8,
    unit: "mmol/L",
    measuredAt: "昨天 07:45",
  },
  {
    id: 2,
    metricLabel: "收缩压",
    value: 128,
    unit: "mmHg",
    measuredAt: "昨天 08:00",
  },
  {
    id: 3,
    metricLabel: "餐后2h血糖",
    value: 8.2,
    unit: "mmol/L",
    measuredAt: "前天 13:10",
  },
]);

const enrollments = ref<PatientEnrollmentResponse[]>([]);
const diseases = ref<DiseaseTemplateResponse[]>([]);

onMounted(() => {
  loadPatientData();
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
  if (enrollments.value.length > 0) {
    const active = enrollments.value.find((e) => e.screeningStatus === "ACTIVE") || enrollments.value[0];
    const d = diseases.value.find((dis) => dis.id === active.diseaseId);
    if (d) return d.code;
  }
  return currentMetricOption.value.diseaseCode || "T2DM";
}

const inferDiseaseCode = resolveDiseaseCode;

async function loadPatientData() {
  await Promise.all([
    loadApprovedInterventions(),
    loadMetricsAndEnrollments(),
  ]);
}

async function loadApprovedInterventions() {
  loadingInterventions.value = true;
  try {
    const list = await clinicalApi.listInterventions(
      patientId.value,
      "PATIENT",
      auth.actorId || String(patientId.value),
      "APPROVED"
    );
    interventions.value = list || [];
  } catch (err: any) {
    ElMessage.error("加载医生干预方案失败: " + (err.message || "未知错误"));
  } finally {
    loadingInterventions.value = false;
  }
}

async function loadMetricsAndEnrollments() {
  try {
    const [metricList, enrollmentList, diseaseList] = await Promise.all([
      clinicalApi.listPatientMetrics(patientId.value).catch(() => [] as MetricRecordResponse[]),
      clinicalApi.listPatientEnrollments(patientId.value).catch(() => [] as PatientEnrollmentResponse[]),
      clinicalApi.listDiseases().catch(() => [] as DiseaseTemplateResponse[]),
    ]);

    enrollments.value = enrollmentList || [];
    diseases.value = diseaseList || [];

    if (metricList && metricList.length > 0) {
      recentMetrics.value = metricList.slice(0, 10).map((m) => {
        const opt = metricOptions.find((o) => o.code === m.metricCode);
        return {
          id: m.id,
          metricLabel: opt ? opt.label : m.metricCode,
          value: m.valueNum,
          unit: m.unit,
          measuredAt: m.measuredAt ? String(m.measuredAt).replace("T", " ").slice(0, 16) : "刚刚",
        };
      });
    }
  } catch {
    // 保持降级 mock 数据
  }
}

function parseInterventionContent(json: string) {
  try {
    const parsed = JSON.parse(json);
    return {
      title: parsed.title || "主治医生干预方案",
      text: parsed.text || parsed.message || parsed.content || json,
    };
  } catch {
    return {
      title: "主治医生干预方案",
      text: json,
    };
  }
}

function getDraftTypeTag(type: string) {
  switch (type) {
    case "DIET_PRESCRIPTION":
      return { text: "饮食建议", type: "success" as const };
    case "EXERCISE_PRESCRIPTION":
      return { text: "运动处方", type: "warning" as const };
    case "MEDICATION_REMINDER":
      return { text: "用药指导", type: "danger" as const };
    case "FOLLOWUP_NOTIFICATION":
      return { text: "随访提醒", type: "primary" as const };
    default:
      return { text: "健康方案", type: "info" as const };
  }
}

async function handleQuickMetricSubmit() {
  const val = Number(quickMetricValue.value);
  if (isNaN(val) || val <= 0) {
    ElMessage.warning("请输入有效的指标数值");
    return;
  }

  submittingQuickMetric.value = true;
  try {
    const option = currentMetricOption.value;
    const nowIso = new Date().toISOString();
    const resolvedDisease = resolveDiseaseCode(option.code);
    await clinicalApi.recordDirectMetric({
      patientId: patientId.value,
      diseaseCode: resolvedDisease,
      metricCode: option.code,
      value: val,
      unit: option.unit,
      measuredAt: nowIso,
    });

    recentMetrics.value.unshift({
      id: Date.now(),
      metricLabel: option.label,
      value: val,
      unit: option.unit,
      measuredAt: "刚刚",
    });

    ElMessage.success(`${option.label} 打卡成功: ${val} ${option.unit}`);
    quickMetricValue.value = "";
  } catch (err: any) {
    ElMessage.error("快速打卡提交失败: " + (err.message || "未知错误"));
  } finally {
    submittingQuickMetric.value = false;
  }
}

function navigateToChat() {
  if (router?.push) {
    router.push("/patient/chat");
  }
}
</script>

<template>
  <div class="patient-home-view">
    <!-- 患者随访欢迎区 -->
    <div class="welcome-card">
      <div class="welcome-header">
        <div>
          <h2 class="welcome-title">您好，{{ auth.displayName || "随访患者" }}</h2>
          <p class="welcome-subtitle">保持平稳心态与规律作息，专病助手陪伴您的健康每一天</p>
        </div>
        <el-tag type="success" effect="dark" size="small" class="patient-status-tag">在管随访中</el-tag>
      </div>

      <div class="chat-cta-banner" @click="navigateToChat">
        <div class="chat-cta-left">
          <div class="chat-cta-icon">
            <el-icon><ChatDotRound /></el-icon>
          </div>
          <div>
            <div class="chat-cta-title">智能健康伴随助手</div>
            <div class="chat-cta-desc">文字自动提取生理指标打卡、高危症状即时监护</div>
          </div>
        </div>
        <el-icon class="chat-cta-arrow"><Right /></el-icon>
      </div>
    </div>

    <!-- 医生下发干预方案区 -->
    <div class="section-card interventions-section">
      <div class="section-header">
        <div class="section-title-wrap">
          <el-icon class="section-icon color-primary"><DocumentChecked /></el-icon>
          <h3 class="section-title">医生下发干预方案</h3>
        </div>
        <el-tag size="small" type="primary" effect="plain">
          {{ interventions.length }} 项方案
        </el-tag>
      </div>

      <div v-if="loadingInterventions" class="loading-state">
        <p>方案加载中...</p>
      </div>

      <div v-else-if="interventions.length === 0" class="empty-state">
        <el-empty description="暂无新下发的方案，请保持当前随访计划" :image-size="64" />
      </div>

      <div v-else class="intervention-list">
        <el-card
          v-for="item in interventions"
          :key="item.id"
          class="intervention-card"
          shadow="hover"
        >
          <div class="intervention-card-header">
            <div class="intervention-title-box">
              <span class="intervention-title">
                {{ parseInterventionContent(item.contentJson).title }}
              </span>
              <el-tag
                :type="getDraftTypeTag(item.draftType).type"
                size="small"
                effect="light"
              >
                {{ getDraftTypeTag(item.draftType).text }}
              </el-tag>
            </div>
            <el-tag type="success" size="small" effect="plain">已审核下发</el-tag>
          </div>

          <div class="intervention-content">
            {{ parseInterventionContent(item.contentJson).text }}
          </div>

          <div class="intervention-footer">
            <span class="reviewer-info">审核医生: {{ item.reviewedBy || "主治医师" }}</span>
            <span class="review-date">
              {{ item.reviewedAt ? new Date(item.reviewedAt).toLocaleDateString() : "近期" }}
            </span>
          </div>
        </el-card>
      </div>
    </div>

    <!-- 快速指标打卡区 -->
    <div class="section-card">
      <div class="section-header">
        <div class="section-title-wrap">
          <el-icon class="section-icon color-warning"><Calendar /></el-icon>
          <h3 class="section-title">快速指标打卡</h3>
        </div>
      </div>

      <el-form class="quick-metric-form" @submit.prevent="handleQuickMetricSubmit">
        <div class="quick-form-row">
          <el-form-item label="指标" class="form-item-select">
            <el-select
              v-model="quickMetricCode"
              data-testid="quick-metric-select"
              placeholder="选择指标"
              class="metric-select"
            >
              <el-option
                v-for="opt in metricOptions"
                :key="opt.code"
                :label="opt.label"
                :value="opt.code"
              />
            </el-select>
          </el-form-item>

          <el-form-item label="测量值" class="form-item-input">
            <el-input
              v-model="quickMetricValue"
              data-testid="quick-metric-input"
              type="number"
              step="0.1"
              placeholder="数值"
              class="metric-input"
            >
              <template #append>{{ currentMetricOption.unit }}</template>
            </el-input>
          </el-form-item>
        </div>

        <el-form-item class="form-item-btn">
          <el-button
            type="primary"
            data-testid="quick-metric-submit"
            :loading="submittingQuickMetric"
            :icon="CircleCheck"
            class="quick-submit-btn"
            @click="handleQuickMetricSubmit"
          >
            立即打卡
          </el-button>
        </el-form-item>
      </el-form>
    </div>

    <!-- 近期指标历史 -->
    <div class="section-card">
      <div class="section-header">
        <div class="section-title-wrap">
          <el-icon class="section-icon color-success"><TrendCharts /></el-icon>
          <h3 class="section-title">近期打卡记录</h3>
        </div>
      </div>

      <div class="recent-metrics-list">
        <div
          v-for="rec in recentMetrics"
          :key="rec.id"
          class="recent-metric-item"
        >
          <div class="metric-item-left">
            <span class="recent-metric-name">{{ rec.metricLabel }}</span>
            <span class="recent-metric-time">{{ rec.measuredAt }}</span>
          </div>
          <div class="metric-item-right">
            <span class="recent-metric-val">{{ rec.value }}</span>
            <span class="recent-metric-unit">{{ rec.unit }}</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.patient-home-view {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr);
  gap: 18px;
  align-items: start;
  width: 100%;
  box-sizing: border-box;
  padding-bottom: 24px;
}

.welcome-card {
  grid-column: 1 / -1;
  background: linear-gradient(135deg, #ecfdf5 0%, #f0f9ff 55%, #ffffff 100%);
  border: 1px solid #d1fae5;
  border-radius: var(--radius-md, 12px);
  padding: 20px;
  box-shadow: var(--shadow-sm);
  display: grid;
  grid-template-columns: minmax(0, 1.2fr) minmax(260px, 1fr);
  gap: 16px;
  align-items: center;
}

.welcome-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 0;
}

.interventions-section {
  grid-row: span 2;
}

@media (max-width: 767px) {
  .patient-home-view {
    grid-template-columns: 1fr;
    gap: 14px;
  }

  .welcome-card {
    grid-template-columns: 1fr;
    padding: 16px;
  }

  .interventions-section {
    grid-row: auto;
  }
}

.welcome-title {
  margin: 0 0 4px 0;
  font-size: 18px;
  font-weight: 700;
  color: var(--text, #303133);
}

.welcome-subtitle {
  margin: 0;
  font-size: 13px;
  color: var(--text-muted, #909399);
  line-height: 1.4;
}

.chat-cta-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background-color: var(--surface, #ffffff);
  border: 1px solid var(--primary-light, #d9ecff);
  border-radius: 8px;
  padding: 10px 12px;
  cursor: pointer;
  transition: all 0.2s ease;
}

.chat-cta-banner:hover {
  background-color: #f0f7ff;
  border-color: var(--primary, #409eff);
}

.chat-cta-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.chat-cta-icon {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background-color: var(--primary-light, #ecf5ff);
  color: var(--primary, #409eff);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
}

.chat-cta-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text, #303133);
}

.chat-cta-desc {
  font-size: 12px;
  color: var(--text-muted, #909399);
}

.chat-cta-arrow {
  color: var(--text-muted, #909399);
  font-size: 16px;
}

.section-card {
  background-color: var(--surface, #ffffff);
  border: 1px solid var(--border, #e4e7ed);
  border-radius: var(--radius-md, 12px);
  padding: 16px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04);
}

.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.section-title-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
}

.section-icon {
  font-size: 18px;
}

.color-primary { color: #409eff; }
.color-warning { color: #e6a23c; }
.color-success { color: #67c23a; }

.section-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--text, #303133);
}

.intervention-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.intervention-card {
  border: 1px solid #e1f3d8;
  background-color: #f0f9eb;
  border-radius: 8px;
}

.intervention-card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}

.intervention-title-box {
  display: flex;
  align-items: center;
  gap: 8px;
}

.intervention-title {
  font-weight: 600;
  font-size: 14px;
  color: var(--text, #303133);
}

.intervention-content {
  font-size: 13px;
  color: #555555;
  line-height: 1.5;
  margin-bottom: 8px;
}

.intervention-footer {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: var(--text-muted, #909399);
}

.quick-metric-form {
  display: flex;
  flex-direction: column;
}

.quick-form-row {
  display: flex;
  gap: 12px;
}

.form-item-select {
  flex: 1;
  margin-bottom: 12px;
}

.form-item-input {
  flex: 1;
  margin-bottom: 12px;
}

.form-item-btn {
  margin-bottom: 0;
}

.metric-select {
  width: 100%;
}

.metric-input {
  width: 100%;
}

.quick-submit-btn {
  width: 100%;
}

.recent-metrics-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.recent-metric-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 8px 12px;
  background-color: var(--surface-hover, #f8f9fa);
  border-radius: 6px;
}

.metric-item-left {
  display: flex;
  flex-direction: column;
}

.recent-metric-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--text, #303133);
}

.recent-metric-time {
  font-size: 11px;
  color: var(--text-muted, #909399);
}

.metric-item-right {
  display: flex;
  align-items: baseline;
  gap: 4px;
}

.recent-metric-val {
  font-size: 16px;
  font-weight: 700;
  color: var(--primary, #409eff);
}

.recent-metric-unit {
  font-size: 12px;
  color: var(--text-muted, #909399);
}
</style>
