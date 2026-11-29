<script setup lang="ts">
import { ref } from "vue";
import { useRouter } from "vue-router";
import { useAuthStore } from "@/stores/auth";
import { User, UserFilled } from "@element-plus/icons-vue";

const router = useRouter();
const auth = useAuthStore();

const doctorId = ref("DOC-1");
const doctorName = ref("李医生");

const patientId = ref("1");
const patientName = ref("张患者");

function handleDoctorLogin() {
  if (!doctorId.value.trim()) return;
  auth.loginAsDoctor(doctorId.value.trim(), doctorName.value.trim() || "主治医师");
  router.push("/doctor/queue");
}

function handlePatientLogin() {
  if (!patientId.value.trim()) return;
  auth.loginAsPatient(patientId.value.trim(), patientName.value.trim() || "随访患者");
  router.push("/patient/home");
}
</script>

<template>
  <div class="login-container">
    <div class="login-header">
      <div class="brand-logo">
        <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M22 12h-4l-3 9L9 3l-3 9H2" />
        </svg>
      </div>
      <h1 class="platform-title">专病管理 AI Agent 协同平台</h1>
      <p class="platform-desc">医疗级全流程专病管理与随访协同工作台</p>
    </div>

    <div class="portal-grid">
      <!-- 医生工作台入口 -->
      <el-card class="portal-card doctor-card" shadow="hover">
        <template #header>
          <div class="card-header-row">
            <div class="card-icon">
              <el-icon :size="20"><UserFilled /></el-icon>
            </div>
            <el-tag type="primary" effect="plain" class="card-badge">DOCTOR PORTAL</el-tag>
          </div>
        </template>

        <h2>医生工作台</h2>
        <p class="card-desc">患者全景视图、AI Copilot 协作、科研工作空间与干预审核</p>

        <el-form label-position="top" @submit.prevent="handleDoctorLogin" class="login-form">
          <el-form-item label="医生工号">
            <el-input
              id="doctor-id"
              v-model="doctorId"
              placeholder="请输入工号，例如 DOC-1"
            />
          </el-form-item>
          <el-form-item label="医生姓名">
            <el-input
              id="doctor-name"
              v-model="doctorName"
              placeholder="请输入姓名"
            />
          </el-form-item>
          <el-button type="primary" class="w-full btn-login" native-type="submit">
            进入医生工作台
          </el-button>
        </el-form>
      </el-card>

      <!-- 患者门户入口 -->
      <el-card class="portal-card patient-card" shadow="hover">
        <template #header>
          <div class="card-header-row">
            <div class="card-icon patient-icon">
              <el-icon :size="20"><User /></el-icon>
            </div>
            <el-tag type="success" effect="plain" class="card-badge">PATIENT PORTAL</el-tag>
          </div>
        </template>

        <h2>患者随访门户</h2>
        <p class="card-desc">每日健康打卡、安全伴学智能体咨询、随访计划查看</p>

        <el-form label-position="top" @submit.prevent="handlePatientLogin" class="login-form">
          <el-form-item label="患者编号 / ID">
            <el-input
              id="patient-id"
              v-model="patientId"
              placeholder="请输入患者编号，例如 1"
            />
          </el-form-item>
          <el-form-item label="患者姓名">
            <el-input
              id="patient-name"
              v-model="patientName"
              placeholder="请输入姓名"
            />
          </el-form-item>
          <el-button type="success" class="w-full btn-login" native-type="submit">
            进入患者随访
          </el-button>
        </el-form>
      </el-card>
    </div>
  </div>
</template>

<style scoped>
.login-container {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 32px 16px;
  background: linear-gradient(180deg, #f0f9ff 0%, var(--bg) 100%);
}

.login-header {
  text-align: center;
  margin-bottom: 36px;
}

.brand-logo {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 56px;
  height: 56px;
  background-color: var(--primary);
  color: white;
  border-radius: 14px;
  margin-bottom: 16px;
  box-shadow: var(--shadow-md);
}

.platform-title {
  font-size: 26px;
  font-weight: 700;
  color: var(--text);
  letter-spacing: -0.02em;
}

.platform-desc {
  font-size: 14px;
  color: var(--text-muted);
  margin-top: 6px;
}

.portal-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 380px));
  gap: 24px;
  width: 100%;
  max-width: 820px;
  justify-content: center;
}

.portal-card {
  border-radius: var(--radius-lg);
  display: flex;
  flex-direction: column;
}

.card-header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-icon {
  width: 40px;
  height: 40px;
  border-radius: var(--radius-md);
  background-color: var(--primary-light);
  color: var(--primary);
  display: flex;
  align-items: center;
  justify-content: center;
}

.card-icon.patient-icon {
  background-color: #ecfdf5;
  color: #059669;
}

.portal-card h2 {
  font-size: 20px;
  font-weight: 600;
  color: var(--text);
  margin-bottom: 6px;
}

.card-desc {
  font-size: 13px;
  color: var(--text-muted);
  line-height: 1.5;
  min-height: 40px;
  margin-bottom: 20px;
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.w-full {
  width: 100%;
}

.btn-login {
  margin-top: 8px;
  height: 40px;
  font-weight: 600;
}

@media (max-width: 480px) {
  .portal-grid {
    grid-template-columns: 1fr;
  }
}
</style>
