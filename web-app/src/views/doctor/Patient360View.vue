<script setup lang="ts">
import { ref, computed, onMounted, getCurrentInstance, watch } from "vue";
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
  type PatientDataQualityResponse,
  type ClinicalEncounterResponse,
  type PatientDiagnosisResponse,
  type MedicationOrderResponse,
  type LabExamReportResponse,
  type ClinicalDocumentResponse,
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

// Full clinical dossier state
const dossierQuality = ref<PatientDataQualityResponse | null>(null);
const encounters = ref<ClinicalEncounterResponse[]>([]);
const diagnoses = ref<PatientDiagnosisResponse[]>([]);
const medications = ref<MedicationOrderResponse[]>([]);
const labExamReports = ref<LabExamReportResponse[]>([]);
const clinicalDocuments = ref<ClinicalDocumentResponse[]>([]);
const activeDossierTab = ref("quality");

// Multi-metric state
const allMetrics = ref<TrendRecord[]>([
  { measuredAt: "2026-01-01 08:00", valueNum: 7.4, unit: "mmol/L", metricCode: "fbg" },
  { measuredAt: "2026-01-02 08:15", valueNum: 6.8, unit: "mmol/L", metricCode: "fbg" },
  { measuredAt: "2026-01-03 07:50", valueNum: 8.1, unit: "mmol/L", metricCode: "fbg" },
  { measuredAt: "2026-01-04 08:10", valueNum: 6.2, unit: "mmol/L", metricCode: "fbg" },
  { measuredAt: "2026-01-05 08:05", valueNum: 5.9, unit: "mmol/L", metricCode: "fbg" },
]);

const activeMetricCode = ref("fbg");

const METRIC_DEFAULTS: Record<
  string,
  { name: string; unit: string; normalMin: number | null; normalMax: number | null }
> = {
  fasting_glucose: { name: "空腹血糖 (FBG)", unit: "mmol/L", normalMin: 3.9, normalMax: 6.1 },
  fbg: { name: "空腹血糖 (FBG)", unit: "mmol/L", normalMin: 3.9, normalMax: 6.1 },
  pbg: { name: "餐后血糖 (PBG)", unit: "mmol/L", normalMin: 4.4, normalMax: 7.8 },
  hba1c: { name: "糖化血红蛋白 (HbA1c)", unit: "%", normalMin: 4.0, normalMax: 6.0 },
  sbp: { name: "收缩压 (SBP)", unit: "mmHg", normalMin: 90, normalMax: 139 },
  dbp: { name: "舒张压 (DBP)", unit: "mmHg", normalMin: 60, normalMax: 89 },
  heart_rate: { name: "静息心率 (HR)", unit: "bpm", normalMin: 60, normalMax: 100 },
  egfr: { name: "肾小球滤过率 (eGFR)", unit: "mL/min/1.73m²", normalMin: 90, normalMax: 130 },
  uacr: { name: "尿白蛋白肌酐比 (UACR)", unit: "mg/g", normalMin: 0, normalMax: 30 },
};

const availableMetricCodes = computed(() => {
  const codes = new Set<string>();
  for (const m of allMetrics.value) {
    if (m.metricCode) {
      codes.add(m.metricCode);
    }
  }
  if (codes.size === 0) {
    codes.add("fbg");
  }
  return Array.from(codes);
});

watch(
  availableMetricCodes,
  (newCodes) => {
    if (newCodes.length > 0 && !newCodes.includes(activeMetricCode.value)) {
      activeMetricCode.value = newCodes[0];
    }
  },
  { immediate: true }
);

const currentMetricRecords = computed(() => {
  const code = activeMetricCode.value.toLowerCase();
  const matched = allMetrics.value.filter(
    (m) => (m.metricCode || "").toLowerCase() === code
  );
  return matched.length > 0 ? matched : allMetrics.value;
});

const currentMetricConfig = computed(() => {
  const code = activeMetricCode.value.toLowerCase();
  const found = METRIC_DEFAULTS[code];
  if (found) {
    return found;
  }
  const first = currentMetricRecords.value[0];
  return {
    name: activeMetricCode.value.toUpperCase(),
    unit: first?.unit || "",
    normalMin: null,
    normalMax: null,
  };
});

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
    const active =
      enrollments.value.find((e) => e.screeningStatus === "ACTIVE") ||
      enrollments.value[0];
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
  if (
    code.includes("glucose") ||
    code === "fbg" ||
    code === "pbg" ||
    code === "hba1c"
  ) {
    return "T2DM";
  }
  if (
    code === "egfr" ||
    code === "uacr" ||
    code.includes("egfr") ||
    code.includes("uacr")
  ) {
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
    let dossierLoaded = false;

    if (typeof clinicalApi.getPatientDossier === "function") {
      try {
        const dossier = await clinicalApi.getPatientDossier(idNum);
        if (dossier && dossier.patient) {
          patient.value = dossier.patient;
          dossierQuality.value = dossier.quality || null;
          encounters.value = dossier.encounters || [];
          diagnoses.value = dossier.diagnoses || [];
          medications.value = dossier.medications || [];
          labExamReports.value = dossier.labExamReports || [];
          clinicalDocuments.value = dossier.clinicalDocuments || [];
          interventions.value = dossier.interventionDrafts || [];
          if (dossier.metrics && dossier.metrics.length > 0) {
            allMetrics.value = dossier.metrics.map((m) => ({
              measuredAt: m.measuredAt,
              valueNum: m.valueNum,
              unit: m.unit,
              metricCode: m.metricCode,
            }));
            if (allMetrics.value.length > 0) {
              activeMetricCode.value = allMetrics.value[0].metricCode || "fbg";
            }
          }
          dossierLoaded = true;
        }
      } catch {
        // Fallback to legacy endpoints if getPatientDossier is not mocked or fails
      }
    }

    if (!dossierLoaded) {
      const [patientList, draftList, metricList, enrollmentList, diseaseList] =
        await Promise.all([
          clinicalApi.listPatients(),
          clinicalApi.listInterventions(idNum, "DOCTOR", auth.actorId || "DOC-1"),
          clinicalApi.listPatientMetrics(idNum).catch(() => [] as MetricRecordResponse[]),
          clinicalApi.listPatientEnrollments(idNum).catch(
            () => [] as PatientEnrollmentResponse[]
          ),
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
        allMetrics.value = metricList.map((m) => ({
          measuredAt: m.measuredAt,
          valueNum: m.valueNum,
          unit: m.unit,
          metricCode: m.metricCode,
        }));
        if (allMetrics.value.length > 0) {
          activeMetricCode.value = allMetrics.value[0].metricCode || "fbg";
        }
      }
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
    allMetrics.value.push({
      measuredAt: now,
      valueNum: num,
      unit: newMetricUnit.value,
      metricCode: newMetricCode.value,
    });
    activeMetricCode.value = newMetricCode.value;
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
          <!-- Left: Multi-Metric Trend Chart & Quick Record -->
          <div class="left-column">
            <!-- Metric Selector Tabs -->
            <div class="metric-tabs-bar">
              <el-radio-group v-model="activeMetricCode" size="small">
                <el-radio-button
                  v-for="code in availableMetricCodes"
                  :key="code"
                  :value="code"
                  :label="code"
                  :data-testid="'metric-tab-' + code"
                >
                  {{ METRIC_DEFAULTS[code.toLowerCase()]?.name || code }}
                </el-radio-button>
              </el-radio-group>
            </div>

            <!-- Dynamic Metric Trend Chart Component -->
            <MetricTrendChart
              :records="currentMetricRecords"
              :normal-min="currentMetricConfig.normalMin"
              :normal-max="currentMetricConfig.normalMax"
              :metric-name="currentMetricConfig.name"
              :unit="currentMetricConfig.unit"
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

        <!-- Full-Domain Clinical Dossier Tabs -->
        <el-card class="dossier-card" shadow="never">
          <template #header>
            <div class="dossier-card-header">
              <h3 class="card-title">全维临床档案数据 (Full Clinical Dossier)</h3>
              <el-tag size="small" type="primary" effect="plain">多源数据融合视图</el-tag>
            </div>
          </template>

          <el-tabs v-model="activeDossierTab" class="dossier-tabs">
            <!-- Quality Tab -->
            <el-tab-pane label="数据质量完整度" name="quality">
              <div v-if="dossierQuality" class="quality-pane">
                <div class="quality-score-box">
                  <div class="score-main">
                    <span class="score-num">{{ dossierQuality.score.toFixed(1) }}</span>
                    <span class="score-sub">数据质量综合得分</span>
                  </div>
                  <el-progress
                    :percentage="Math.round(dossierQuality.score)"
                    :status="dossierQuality.score >= 80 ? 'success' : dossierQuality.score >= 60 ? 'warning' : 'exception'"
                    :stroke-width="12"
                    style="width: 200px;"
                  />
                </div>

                <div class="quality-dimensions-grid">
                  <div class="dim-card">
                    <span class="dim-title">患者基线分</span>
                    <span class="dim-score">{{ dossierQuality.baselineScore }}</span>
                  </div>
                  <div class="dim-card">
                    <span class="dim-title">就诊记录分</span>
                    <span class="dim-score">{{ dossierQuality.encounterScore }}</span>
                  </div>
                  <div class="dim-card">
                    <span class="dim-title">诊断记录分</span>
                    <span class="dim-score">{{ dossierQuality.diagnosisScore }}</span>
                  </div>
                  <div class="dim-card">
                    <span class="dim-title">用药医嘱分</span>
                    <span class="dim-score">{{ dossierQuality.medicationScore }}</span>
                  </div>
                  <div class="dim-card">
                    <span class="dim-title">检验检查分</span>
                    <span class="dim-score">{{ dossierQuality.reportScore }}</span>
                  </div>
                  <div class="dim-card">
                    <span class="dim-title">监测指标分</span>
                    <span class="dim-score">{{ dossierQuality.metricScore }}</span>
                  </div>
                </div>

                <div v-if="dossierQuality.missingDomains && dossierQuality.missingDomains.length > 0" class="missing-alert-box">
                  <span class="alert-label">缺失临床域:</span>
                  <el-tag
                    v-for="domain in dossierQuality.missingDomains"
                    :key="domain"
                    type="danger"
                    size="small"
                    style="margin-right: 6px;"
                  >
                    {{ domain }}
                  </el-tag>
                </div>
              </div>
              <div v-else class="empty-tab-text">暂无数据质量评级记录</div>
            </el-tab-pane>

            <!-- Encounters Tab -->
            <el-tab-pane label="就诊记录" name="encounters">
              <el-table :data="encounters" size="small" stripe style="width: 100%">
                <el-table-column prop="encounterNo" label="就诊流水号" width="140" />
                <el-table-column prop="encounterType" label="就诊类型" width="100">
                  <template #default="{ row }">
                    <el-tag size="small" effect="plain">{{ row.encounterType }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="department" label="科室" width="120" />
                <el-table-column prop="attendingDoctor" label="接诊医生" width="110" />
                <el-table-column prop="visitAt" label="就诊时间" width="160" />
                <el-table-column prop="dischargeAt" label="出院时间" width="160">
                  <template #default="{ row }">{{ row.dischargeAt || "-" }}</template>
                </el-table-column>
                <el-table-column prop="chiefComplaint" label="主诉" />
              </el-table>
              <div v-if="encounters.length === 0" class="empty-tab-text">暂无就诊记录</div>
            </el-tab-pane>

            <!-- Diagnoses Tab -->
            <el-tab-pane label="ICD-10 诊断" name="diagnoses">
              <el-table :data="diagnoses" size="small" stripe style="width: 100%">
                <el-table-column prop="icd10Code" label="ICD-10编码" width="130">
                  <template #default="{ row }">
                    <el-tag type="info" size="small">{{ row.icd10Code }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="diseaseName" label="诊断疾病名称" width="220" />
                <el-table-column prop="diagnosisType" label="诊断类别" width="110">
                  <template #default="{ row }">
                    <el-tag size="small" effect="plain">{{ row.diagnosisType }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="diagnosedAt" label="确诊时间" width="160" />
                <el-table-column prop="sourceStatus" label="状态" width="110" />
              </el-table>
              <div v-if="diagnoses.length === 0" class="empty-tab-text">暂无诊断记录</div>
            </el-tab-pane>

            <!-- Medications Tab -->
            <el-tab-pane label="用药医嘱" name="medications">
              <el-table :data="medications" size="small" stripe style="width: 100%">
                <el-table-column prop="drugName" label="商品名/医嘱名称" width="180" />
                <el-table-column prop="genericName" label="通用名(标准化)" width="180">
                  <template #default="{ row }">
                    <el-tag size="small" type="success" effect="plain">{{ row.genericName }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="dosage" label="单次剂量" width="110" />
                <el-table-column prop="frequency" label="频次" width="90" />
                <el-table-column prop="route" label="给药途径" width="100" />
                <el-table-column prop="startDate" label="起始时间" width="140" />
                <el-table-column prop="status" label="状态" width="100">
                  <template #default="{ row }">
                    <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'info'" size="small">
                      {{ row.status }}
                    </el-tag>
                  </template>
                </el-table-column>
              </el-table>
              <div v-if="medications.length === 0" class="empty-tab-text">暂无用药医嘱记录</div>
            </el-tab-pane>

            <!-- Lab/Exam Reports Tab -->
            <el-tab-pane label="检验检查报告" name="reports">
              <el-table :data="labExamReports" size="small" stripe style="width: 100%">
                <el-table-column prop="reportType" label="报告类别" width="100" />
                <el-table-column prop="reportName" label="报告项目" width="200" />
                <el-table-column prop="abnormalFlag" label="判定" width="90">
                  <template #default="{ row }">
                    <el-tag :type="row.abnormalFlag ? 'danger' : 'success'" size="small">
                      {{ row.abnormalFlag ? "异常" : "正常" }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="reportedAt" label="报告时间" width="160" />
                <el-table-column prop="summaryText" label="结果小结" />
                <el-table-column prop="itemsJson" label="明细 JSON" width="220">
                  <template #default="{ row }">
                    <div class="json-cell">{{ row.itemsJson }}</div>
                  </template>
                </el-table-column>
              </el-table>
              <div v-if="labExamReports.length === 0" class="empty-tab-text">暂无检验检查报告</div>
            </el-tab-pane>

            <!-- Clinical Documents Tab -->
            <el-tab-pane label="病历文书" name="documents">
              <el-table :data="clinicalDocuments" size="small" stripe style="width: 100%">
                <el-table-column prop="docType" label="文书类型" width="150">
                  <template #default="{ row }">
                    <el-tag type="info" size="small">{{ row.docType }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="title" label="文书标题" width="220" />
                <el-table-column prop="authoredAt" label="记录时间" width="160" />
                <el-table-column prop="contentText" label="正文内容" />
              </el-table>
              <div v-if="clinicalDocuments.length === 0" class="empty-tab-text">暂无病历文书</div>
            </el-tab-pane>
          </el-tabs>
        </el-card>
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

.metric-tabs-bar {
  display: flex;
  align-items: center;
  padding-bottom: 4px;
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

/* Dossier Card */
.dossier-card {
  border-radius: var(--radius-md);
}

.dossier-card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.quality-pane {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 8px 0;
}

.quality-score-box {
  display: flex;
  align-items: center;
  gap: 24px;
  padding: 16px;
  background: #f8fafc;
  border-radius: var(--radius-sm);
}

.score-main {
  display: flex;
  flex-direction: column;
}

.score-num {
  font-size: 28px;
  font-weight: 700;
  color: var(--primary);
}

.score-sub {
  font-size: 12px;
  color: var(--text-muted);
}

.quality-dimensions-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(130px, 1fr));
  gap: 12px;
}

.dim-card {
  background: #f8fafc;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.dim-title {
  font-size: 12px;
  color: var(--text-muted);
}

.dim-score {
  font-size: 16px;
  font-weight: 600;
  color: var(--text);
}

.missing-alert-box {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--danger);
  padding: 8px 12px;
  background: #fef2f2;
  border-radius: var(--radius-sm);
}

.empty-tab-text {
  padding: 24px;
  text-align: center;
  color: var(--text-muted);
  font-size: 13px;
}

.json-cell {
  font-family: monospace;
  font-size: 11px;
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
