<script setup lang="ts">
import { computed, getCurrentInstance } from "vue";
import { useRouter, useRoute } from "vue-router";
import { useAuthStore } from "@/stores/auth";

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
  <div class="doctor-layout">
    <header class="doctor-header">
      <div class="brand">
        <span class="brand-badge">专病工作台</span>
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
          <span class="user-role-badge">主治医师</span>
          <span class="user-name">{{ doctorName }}</span>
        </div>
        <button
          type="button"
          class="logout-btn"
          data-testid="logout-btn"
          @click="handleLogout"
        >
          退出
        </button>
      </div>
    </header>

    <main class="doctor-main">
      <router-view />
    </main>
  </div>
</template>

<style scoped>
.doctor-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: var(--bg);
}

.doctor-header {
  height: 64px;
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
  background: var(--primary);
  color: #ffffff;
  font-size: 11px;
  font-weight: 600;
  padding: 3px 8px;
  border-radius: var(--radius-sm);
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

.user-role-badge {
  font-size: 12px;
  color: var(--primary);
  background: var(--primary-light);
  padding: 2px 6px;
  border-radius: 4px;
}

.user-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--text);
}

.logout-btn {
  background: transparent;
  color: var(--text-muted);
  border: 1px solid var(--border);
  padding: 6px 12px;
  border-radius: var(--radius-sm);
  font-size: 13px;
}

.logout-btn:hover {
  background: var(--danger-light);
  color: var(--danger);
  border-color: var(--danger);
}

.doctor-main {
  flex: 1;
  padding: 24px;
  max-width: 1400px;
  width: 100%;
  margin: 0 auto;
}
</style>
