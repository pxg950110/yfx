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
const patientId = computed(() => auth.actorId || "1");

const currentPath = computed(() => {
  return route?.path || (instance?.proxy as any)?.$route?.path || "";
});

const currentPageTitle = computed(() => {
  const meta = route?.meta || (instance?.proxy as any)?.$route?.meta || {};
  return (meta.title as string) || "慢病随访门户";
});

const currentPageSubtitle = computed(() => {
  const meta = route?.meta || (instance?.proxy as any)?.$route?.meta || {};
  return (meta.subtitle as string) || "日常指标记录与安全伴学问答";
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
    <!-- 顶部响应式导航头（桌面端集成水平导航，移动端自动精简为微栏） -->
    <header class="patient-header">
      <div class="patient-header-inner">
        <div class="patient-brand">
          <div class="patient-logo" aria-hidden="true">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z" />
            </svg>
          </div>
          <div class="brand-text">
            <div class="brand-row">
              <span class="patient-app-title">慢病随访管家</span>
              <el-tag type="success" effect="light" size="small" class="patient-role-tag">
                患者端
              </el-tag>
            </div>
            <span class="brand-subtitle">{{ currentPageSubtitle }}</span>
          </div>
        </div>

        <!-- 响应式导航（桌面端居顶分段按钮，移动端自动固定底部 Tab Bar） -->
        <nav class="patient-nav" aria-label="患者端主导航">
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

        <div class="patient-user-box">
          <div class="user-pill">
            <el-icon class="user-avatar-icon"><User /></el-icon>
            <span class="patient-user-name">{{ patientName }}</span>
            <span class="patient-user-id">#{{ patientId }}</span>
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
      </div>
    </header>

    <!-- 桌面端上下文摘要条 -->
    <div class="patient-subbar">
      <div class="patient-subbar-inner">
        <span class="subbar-title">{{ currentPageTitle }}</span>
        <span class="subbar-safety-tip">AI 伴学答复仅供参考，突发急症请立即拨打 120 就医</span>
      </div>
    </div>

    <!-- 主视图区 -->
    <main class="patient-main-container">
      <div class="patient-content-shell">
        <router-view />
      </div>
    </main>
  </div>
</template>

<style scoped>
.patient-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background: linear-gradient(180deg, #ecfdf5 0%, var(--bg, #f4f7fb) 220px);
  width: 100%;
  box-sizing: border-box;
  overflow-x: hidden;
}

.patient-header {
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: blur(10px);
  border-bottom: 1px solid var(--border, #e2e8f0);
  position: sticky;
  top: 0;
  z-index: 30;
  box-shadow: var(--shadow-xs);
}

.patient-header-inner {
  max-width: 1120px;
  margin: 0 auto;
  padding: 10px 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.patient-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.patient-logo {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  background: linear-gradient(135deg, var(--accent-emerald, #059669) 0%, #047857 100%);
  color: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  box-shadow: 0 4px 10px rgba(5, 150, 105, 0.22);
}

.brand-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.brand-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.patient-app-title {
  font-size: 16px;
  font-weight: 700;
  color: var(--text, #0f172a);
  white-space: nowrap;
}

.patient-role-tag {
  font-weight: 600;
}

.brand-subtitle {
  font-size: 11.5px;
  color: var(--text-muted, #64748b);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 桌面端分段水平导航 */
.patient-nav {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px;
  background: var(--surface-muted, #f8fafc);
  border: 1px solid var(--border, #e2e8f0);
  border-radius: 999px;
}

.nav-tab {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 6px 16px;
  border-radius: 999px;
  text-decoration: none;
  color: var(--text-muted, #64748b);
  font-size: 13.5px;
  font-weight: 500;
  transition: all 0.2s ease;
  white-space: nowrap;
}

.nav-tab-icon {
  font-size: 16px;
}

.nav-tab:hover {
  color: var(--accent-emerald, #059669);
}

.nav-tab.active,
.nav-tab.router-link-active {
  background: var(--surface, #ffffff);
  color: var(--accent-emerald, #059669);
  font-weight: 600;
  box-shadow: var(--shadow-sm);
}

.patient-user-box {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.user-pill {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border-radius: 999px;
  background: var(--surface-muted, #f8fafc);
  border: 1px solid var(--border, #e2e8f0);
}

.user-avatar-icon {
  font-size: 14px;
  color: var(--accent-emerald, #059669);
}

.patient-user-name {
  font-size: 13px;
  color: var(--text, #0f172a);
  font-weight: 600;
  max-width: 96px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.patient-user-id {
  font-size: 11px;
  color: var(--text-subtle, #94a3b8);
}

.patient-logout-btn {
  padding: 5px 10px;
  font-size: 12px;
}

.patient-subbar {
  background: transparent;
}

.patient-subbar-inner {
  max-width: 1120px;
  margin: 0 auto;
  padding: 14px 20px 4px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.subbar-title {
  font-size: 18px;
  font-weight: 700;
  color: var(--text, #0f172a);
}

.subbar-safety-tip {
  font-size: 12px;
  color: var(--text-muted, #64748b);
  background: rgba(255, 255, 255, 0.8);
  border: 1px solid var(--border, #e2e8f0);
  padding: 4px 12px;
  border-radius: 999px;
}

.patient-main-container {
  flex: 1;
  width: 100%;
  padding: 14px 20px 32px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
}

.patient-content-shell {
  max-width: 1120px;
  width: 100%;
  margin: 0 auto;
  flex: 1;
  display: flex;
  flex-direction: column;
}

/* ==================== 移动端自适应（< 768px 切换底部导航栏） ==================== */
@media (max-width: 767px) {
  .patient-header-inner {
    padding: 10px 14px;
  }

  .brand-subtitle,
  .patient-user-id,
  .patient-subbar {
    display: none;
  }

  .patient-logo {
    width: 30px;
    height: 30px;
    border-radius: 8px;
  }

  .patient-app-title {
    font-size: 15px;
  }

  .patient-main-container {
    padding: 12px 12px calc(72px + env(safe-area-inset-bottom, 0px));
  }

  .patient-nav {
    position: fixed;
    bottom: 0;
    left: 0;
    right: 0;
    height: calc(58px + env(safe-area-inset-bottom, 0px));
    padding: 4px 12px env(safe-area-inset-bottom, 0px);
    background: rgba(255, 255, 255, 0.96);
    backdrop-filter: blur(12px);
    border: none;
    border-top: 1px solid var(--border, #e2e8f0);
    border-radius: 0;
    justify-content: space-around;
    z-index: 40;
    box-shadow: 0 -4px 14px rgba(15, 23, 42, 0.06);
  }

  .nav-tab {
    flex: 1;
    height: 46px;
    flex-direction: column;
    gap: 2px;
    padding: 4px 8px;
    border-radius: 10px;
  }

  .nav-tab-icon {
    font-size: 19px;
  }

  .nav-tab-text {
    font-size: 11px;
  }

  .nav-tab.active,
  .nav-tab.router-link-active {
    background: var(--accent-emerald-light, #ecfdf5);
    box-shadow: none;
  }
}
</style>
