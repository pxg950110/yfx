<script setup lang="ts">
import { computed, getCurrentInstance } from "vue";
import { useRouter, useRoute } from "vue-router";
import { useAuthStore } from "@/stores/auth";
import { SwitchButton } from "@element-plus/icons-vue";

const auth = useAuthStore();
const router = useRouter();
const route = useRoute();
const instance = getCurrentInstance();

const doctorName = computed(() => auth.displayName || auth.actorId || "医生");

const currentPath = computed(() => {
  return route?.path || (instance?.proxy as any)?.$route?.path || "";
});

const navItems = [
  { path: "/doctor/queue", label: "患者队列与审核" },
  { path: "/doctor/data-center", label: "AI 数据中心" },
  { path: "/doctor/knowledge", label: "专病知识中心" },
  { path: "/doctor/research", label: "科研工作空间" },
  { path: "/doctor/config", label: "病种指标配置" },
];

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
  <el-container class="doctor-layout">
    <el-header class="doctor-header" height="64px">
      <div class="brand">
        <el-tag type="primary" effect="dark" class="brand-badge">专病工作台</el-tag>
        <h1 class="brand-title">专病大模型临床科研平台</h1>
      </div>

      <nav class="doctor-nav">
        <router-link
          v-for="item in navItems"
          :key="item.path"
          :to="item.path"
          class="nav-link"
          :class="{ active: currentPath.startsWith(item.path) }"
        >
          {{ item.label }}
        </router-link>
      </nav>

      <div class="user-profile">
        <div class="user-info">
          <el-tag type="info" size="small" class="user-role-badge">主治医师</el-tag>
          <span class="user-name">{{ doctorName }}</span>
        </div>
        <el-button
          type="danger"
          plain
          size="small"
          class="logout-btn"
          data-testid="logout-btn"
          :icon="SwitchButton"
          @click="handleLogout"
        >
          退出
        </el-button>
      </div>
    </el-header>

    <el-main class="doctor-main">
      <router-view />
    </el-main>
  </el-container>
</template>

<style scoped>
.doctor-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: var(--bg);
}

.doctor-header {
  background: var(--surface);
  border-bottom: 1px solid var(--border);
  padding: 0 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  box-shadow: var(--shadow-sm);
  position: sticky;
  top: 0;
  z-index: 20;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
}

.brand-badge {
  font-weight: 600;
  letter-spacing: 0.5px;
}

.brand-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text);
}

.doctor-nav {
  display: flex;
  gap: 8px;
}

.nav-link {
  color: var(--text-muted);
  font-size: 14px;
  font-weight: 500;
  padding: 8px 14px;
  border-radius: var(--radius-sm);
  transition: all 0.2s ease;
}

.nav-link:hover {
  background-color: var(--surface-hover);
  color: var(--primary);
}

.nav-link.active,
.nav-link.router-link-active {
  background-color: var(--primary-light);
  color: var(--primary-hover);
  font-weight: 600;
}

.user-profile {
  display: flex;
  align-items: center;
  gap: 16px;
}

.user-info {
  display: flex;
  align-items: center;
  gap: 8px;
}

.user-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--text);
}

.doctor-main {
  flex: 1;
  padding: 24px;
  max-width: 1400px;
  width: 100%;
  margin: 0 auto;
}
</style>
