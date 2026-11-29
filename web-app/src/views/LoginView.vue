<script setup lang="ts">
import { ref } from "vue";
import { useRouter } from "vue-router";
import { useAuthStore } from "@/stores/auth";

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
      <div class="portal-card doctor-card">
        <div class="card-badge">DOCTOR PORTAL</div>
        <div class="card-icon">
          <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
            <circle cx="9" cy="7" r="4" />
            <line x1="19" y1="8" x2="19" y2="14" />
            <line x1="22" y1="11" x2="16" y2="11" />
          </svg>
        </div>
        <h2>医生工作台</h2>
        <p class="card-desc">患者全景视图、AI Copilot 协作、科研工作空间与干预审核</p>

        <form @submit.prevent="handleDoctorLogin" class="login-form">
          <div class="form-group">
            <label for="doctor-id">医生工号</label>
            <input
              id="doctor-id"
              v-model="doctorId"
              type="text"
              placeholder="请输入工号，例如 DOC-1"
              required
            />
          </div>
          <div class="form-group">
            <label for="doctor-name">医生姓名</label>
            <input
              id="doctor-name"
              v-model="doctorName"
              type="text"
              placeholder="请输入姓名"
            />
          </div>
          <button type="submit" class="btn btn-primary">
            进入医生工作台
          </button>
        </form>
      </div>

      <!-- 患者门户入口 -->
      <div class="portal-card patient-card">
        <div class="card-badge patient-badge">PATIENT PORTAL</div>
        <div class="card-icon patient-icon">
          <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" />
            <circle cx="12" cy="7" r="4" />
          </svg>
        </div>
        <h2>患者随访门户</h2>
        <p class="card-desc">每日健康打卡、安全伴学智能体咨询、随访计划查看</p>

        <form @submit.prevent="handlePatientLogin" class="login-form">
          <div class="form-group">
            <label for="patient-id">患者编号 / ID</label>
            <input
              id="patient-id"
              v-model="patientId"
              type="text"
              placeholder="请输入患者编号，例如 1"
              required
            />
          </div>
          <div class="form-group">
            <label for="patient-name">患者姓名</label>
            <input
              id="patient-name"
              v-model="patientName"
              type="text"
              placeholder="请输入姓名"
            />
          </div>
          <button type="submit" class="btn btn-patient">
            进入患者随访
          </button>
        </form>
      </div>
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
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  padding: 28px;
  box-shadow: var(--shadow-md);
  display: flex;
  flex-direction: column;
  position: relative;
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.portal-card:hover {
  transform: translateY(-2px);
  box-shadow: var(--shadow-lg);
}

.card-badge {
  position: absolute;
  top: 20px;
  right: 20px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.05em;
  padding: 3px 8px;
  border-radius: 9999px;
  background-color: var(--primary-light);
  color: var(--primary-hover);
}

.card-badge.patient-badge {
  background-color: #ecfdf5;
  color: #047857;
}

.card-icon {
  width: 44px;
  height: 44px;
  border-radius: var(--radius-md);
  background-color: var(--primary-light);
  color: var(--primary);
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 16px;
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
  gap: 16px;
}

.form-group {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.form-group label {
  font-size: 13px;
  font-weight: 500;
  color: var(--text);
}

.form-group input {
  padding: 10px 12px;
  font-size: 14px;
  background-color: #fff;
  transition: border-color 0.15s, box-shadow 0.15s;
}

.btn {
  padding: 11px 16px;
  font-size: 14px;
  font-weight: 600;
  border-radius: var(--radius-sm);
  margin-top: 4px;
}

.btn-primary {
  background-color: var(--primary);
  color: white;
}

.btn-primary:hover {
  background-color: var(--primary-hover);
}

.btn-patient {
  background-color: #059669;
  color: white;
}

.btn-patient:hover {
  background-color: #047857;
}

@media (max-width: 480px) {
  .portal-grid {
    grid-template-columns: 1fr;
  }
}
</style>
