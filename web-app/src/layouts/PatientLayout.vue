<script setup lang="ts">
import { computed, getCurrentInstance } from "vue";
import { useRouter, useRoute } from "vue-router";
import { useAuthStore } from "@/stores/auth";
import {
  House,
  ChatDotRound,
  SwitchButton,
  User,
} from "@element-plus/icons-vue";

const auth = useAuthStore();
const router = useRouter();
const route = useRoute();
const instance = getCurrentInstance();

const patientName = computed(() => auth.displayName || "随访患者");

const currentPath = computed(() => {
  return route?.path || (instance?.proxy as any)?.$route?.path || "";
});

function handleLogout() {
  auth.logout();
  if (router?.push) {
    router.push("/login");
  } else if ((instance?.proxy as any)?.$router?.push) {
    (instance?.proxy as any).$router.push("/login");
  }
}
</script>

<template>
  <div class="patient-layout">
    <!-- 顶部移动端患者微栏 -->
    <header class="patient-header">
      <div class="patient-brand">
        <el-tag type="success" effect="dark" size="small" class="patient-role-tag">
          患者端
        </el-tag>
        <span class="patient-app-title">慢病随访管家</span>
      </div>

      <div class="patient-user-box">
        <div class="user-info">
          <el-icon class="user-avatar-icon"><User /></el-icon>
          <span class="patient-user-name">{{ patientName }}</span>
        </div>
        <el-button
          type="danger"
          plain
          size="small"
          class="patient-logout-btn"
          data-testid="logout-btn"
          :icon="SwitchButton"
          @click="handleLogout"
        >
          退出
        </el-button>
      </div>
    </header>

    <!-- 主视图区 -->
    <main class="patient-main-container">
      <router-view />
    </main>

    <!-- 底部固定移动导航栏 -->
    <nav class="patient-bottom-nav">
      <router-link
        to="/patient/home"
        class="nav-tab"
        :class="{ active: currentPath.startsWith('/patient/home') }"
        data-testid="nav-home"
      >
        <el-icon class="nav-tab-icon"><House /></el-icon>
        <span class="nav-tab-text">随访首页</span>
      </router-link>

      <router-link
        to="/patient/chat"
        class="nav-tab"
        :class="{ active: currentPath.startsWith('/patient/chat') }"
        data-testid="nav-chat"
      >
        <el-icon class="nav-tab-icon"><ChatDotRound /></el-icon>
        <span class="nav-tab-text">伴随问答</span>
      </router-link>
    </nav>
  </div>
</template>

<style scoped>
.patient-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: var(--bg, #f5f7fa);
  max-width: 480px;
  margin: 0 auto;
  width: 100%;
  box-sizing: border-box;
  position: relative;
  overflow-x: hidden;
  box-shadow: 0 0 16px rgba(0, 0, 0, 0.05);
}

.patient-header {
  background: var(--surface, #ffffff);
  border-bottom: 1px solid var(--border, #e4e7ed);
  padding: 10px 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  position: sticky;
  top: 0;
  z-index: 20;
}

.patient-brand {
  display: flex;
  align-items: center;
  gap: 8px;
}

.patient-role-tag {
  font-weight: 600;
}

.patient-app-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text, #303133);
}

.patient-user-box {
  display: flex;
  align-items: center;
  gap: 10px;
}

.user-info {
  display: flex;
  align-items: center;
  gap: 4px;
}

.user-avatar-icon {
  font-size: 14px;
  color: var(--text-muted, #909399);
}

.patient-user-name {
  font-size: 13px;
  color: var(--text, #303133);
  font-weight: 500;
  max-width: 90px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.patient-logout-btn {
  padding: 5px 8px;
  font-size: 12px;
}

.patient-main-container {
  flex: 1;
  padding: 12px 14px 72px 14px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
}

.patient-bottom-nav {
  position: fixed;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  max-width: 480px;
  width: 100%;
  height: 56px;
  background: var(--surface, #ffffff);
  border-top: 1px solid var(--border, #e4e7ed);
  display: flex;
  align-items: center;
  justify-content: space-around;
  z-index: 30;
  box-shadow: 0 -2px 10px rgba(0, 0, 0, 0.05);
  box-sizing: border-box;
}

.nav-tab {
  flex: 1;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  text-decoration: none;
  color: var(--text-muted, #909399);
  transition: all 0.2s ease;
}

.nav-tab-icon {
  font-size: 20px;
}

.nav-tab-text {
  font-size: 11px;
  font-weight: 500;
}

.nav-tab:hover {
  color: var(--primary, #409eff);
}

.nav-tab.active,
.nav-tab.router-link-active {
  color: var(--primary, #409eff);
  font-weight: 600;
}
</style>
