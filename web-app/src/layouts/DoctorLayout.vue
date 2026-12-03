<script setup lang="ts">
import { computed, getCurrentInstance, ref, watch } from "vue";
import { useRouter, useRoute } from "vue-router";
import { useAuthStore } from "@/stores/auth";
import {
  SwitchButton,
  Fold,
  Expand,
  Menu,
  Close,
  ArrowRight,
  List,
  DataLine,
  Reading,
  TrendCharts,
  Setting,
  UserFilled,
  Opportunity,
  Search,
  Guide,
  InfoFilled,
} from "@element-plus/icons-vue";

interface NavItem {
  path: string;
  label: string;
  shortDesc: string;
  icon: any;
}

interface NavGroup {
  title: string;
  items: NavItem[];
}

const SIDEBAR_STORAGE_KEY = "yfx_doctor_sidebar_collapsed";
const RIGHT_PANEL_STORAGE_KEY = "yfx_doctor_right_panel_open";

function readStoredFlag(key: string, fallback: boolean): boolean {
  try {
    const val = window.localStorage.getItem(key);
    if (val === "true") return true;
    if (val === "false") return false;
  } catch {
    // Ignore storage access errors in restricted environments or unit tests
  }
  return fallback;
}

function writeStoredFlag(key: string, value: boolean) {
  try {
    window.localStorage.setItem(key, String(value));
  } catch {
    // Ignore storage access errors
  }
}

const auth = useAuthStore();
const router = useRouter();
const route = useRoute();
const instance = getCurrentInstance();

const isSidebarCollapsed = ref(readStoredFlag(SIDEBAR_STORAGE_KEY, false));
const isMobileDrawerOpen = ref(false);
const isRightPanelOpen = ref(readStoredFlag(RIGHT_PANEL_STORAGE_KEY, false));
const quickPatientId = ref("");

const doctorName = computed(() => auth.displayName || auth.actorId || "医生");
const doctorActorId = computed(() => auth.actorId || "DOC-1");

const currentPath = computed(() => {
  return route?.path || (instance?.proxy as any)?.$route?.path || "";
});

const currentRouteMeta = computed(() => {
  const meta = route?.meta || (instance?.proxy as any)?.$route?.meta || {};
  return {
    title: (meta.title as string) || "专病工作台",
    group: (meta.group as string) || "临床工作台",
    subtitle: (meta.subtitle as string) || "多智能体协同专病诊疗与科研管理",
    parentTitle: (meta.parentTitle as string) || "",
    parentPath: (meta.parentPath as string) || "",
  };
});

const navGroups: NavGroup[] = [
  {
    title: "临床诊疗",
    items: [
      {
        path: "/doctor/queue",
        label: "患者队列与审核",
        shortDesc: "预警处置、入组与提取审核",
        icon: List,
      },
      {
        path: "/doctor/data-center",
        label: "AI 数据中心",
        shortDesc: "数据治理、连接器与合成工厂",
        icon: DataLine,
      },
    ],
  },
  {
    title: "知识与科研",
    items: [
      {
        path: "/doctor/knowledge",
        label: "专病知识中心",
        shortDesc: "指南审校与冲突裁决",
        icon: Reading,
      },
      {
        path: "/doctor/research",
        label: "科研工作空间",
        shortDesc: "队列筛选与脱敏导出",
        icon: TrendCharts,
      },
      {
        path: "/doctor/config",
        label: "病种指标配置",
        shortDesc: "模板与随访阈值规则",
        icon: Setting,
      },
    ],
  },
];

function isRouteActive(itemPath: string): boolean {
  if (itemPath === "/doctor/queue" && currentPath.value.startsWith("/doctor/patients/")) {
    return true;
  }
  return currentPath.value.startsWith(itemPath);
}

function toggleSidebarCollapse() {
  isSidebarCollapsed.value = !isSidebarCollapsed.value;
  writeStoredFlag(SIDEBAR_STORAGE_KEY, isSidebarCollapsed.value);
}

function toggleRightPanel() {
  isRightPanelOpen.value = !isRightPanelOpen.value;
  writeStoredFlag(RIGHT_PANEL_STORAGE_KEY, isRightPanelOpen.value);
}

function openRightPanelSection() {
  if (!isRightPanelOpen.value) {
    isRightPanelOpen.value = true;
    writeStoredFlag(RIGHT_PANEL_STORAGE_KEY, true);
  }
}

function navigateTo(path: string) {
  isMobileDrawerOpen.value = false;
  if (router?.push) {
    router.push(path);
  } else if ((instance?.proxy as any)?.$router?.push) {
    (instance?.proxy as any).$router.push(path);
  }
}

function handleQuickPatientJump() {
  const id = quickPatientId.value.trim();
  if (!id) return;
  navigateTo(`/doctor/patients/${encodeURIComponent(id)}`);
  quickPatientId.value = "";
}

function handleLogout() {
  auth.logout();
  navigateTo("/login");
}

watch(currentPath, () => {
  isMobileDrawerOpen.value = false;
});
</script>

<template>
  <div
    class="doctor-layout"
    :class="{
      'sidebar-collapsed': isSidebarCollapsed,
      'right-panel-open': isRightPanelOpen,
    }"
  >
    <!-- 移动端抽屉遮罩 -->
    <div
      v-if="isMobileDrawerOpen"
      class="mobile-backdrop"
      @click="isMobileDrawerOpen = false"
    />

    <!-- 左侧主功能导航栏 -->
    <aside
      class="doctor-sidebar"
      :class="{ 'mobile-open': isMobileDrawerOpen }"
      aria-label="医生端主导航"
    >
      <div class="sidebar-brand">
        <div class="brand-mark" aria-hidden="true">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
            <path d="M22 12h-4l-3 9L9 3l-3 9H2" />
          </svg>
        </div>
        <div v-if="!isSidebarCollapsed" class="brand-copy">
          <span class="brand-title">专病工作台</span>
          <span class="brand-sub">AI Clinical Hub</span>
        </div>
        <button
          type="button"
          class="mobile-close-btn"
          aria-label="关闭导航菜单"
          @click="isMobileDrawerOpen = false"
        >
          <el-icon><Close /></el-icon>
        </button>
      </div>

      <nav class="doctor-nav">
        <div v-for="group in navGroups" :key="group.title" class="nav-group">
          <div v-if="!isSidebarCollapsed" class="nav-group-label">{{ group.title }}</div>
          <div v-else class="nav-group-divider" />

          <router-link
            v-for="item in group.items"
            :key="item.path"
            :to="item.path"
            class="nav-link"
            :class="{ active: isRouteActive(item.path) }"
            :title="isSidebarCollapsed ? `${item.label} - ${item.shortDesc}` : item.label"
            @click="isMobileDrawerOpen = false"
          >
            <el-icon class="nav-icon"><component :is="item.icon" /></el-icon>
            <div v-if="!isSidebarCollapsed" class="nav-text">
              <span class="nav-label">{{ item.label }}</span>
              <span class="nav-desc">{{ item.shortDesc }}</span>
            </div>
          </router-link>
        </div>
      </nav>

      <div class="sidebar-footer">
        <div class="engine-status" :title="isSidebarCollapsed ? 'AI 协同引擎在线' : undefined">
          <span class="status-dot" />
          <span v-if="!isSidebarCollapsed" class="status-text">AI 协同引擎在线</span>
        </div>
        <button
          type="button"
          class="collapse-btn"
          data-testid="sidebar-collapse-btn"
          :title="isSidebarCollapsed ? '展开左侧导航' : '收起左侧导航'"
          @click="toggleSidebarCollapse"
        >
          <el-icon>
            <Expand v-if="isSidebarCollapsed" />
            <Fold v-else />
          </el-icon>
        </button>
      </div>
    </aside>

    <!-- 右侧主工作区容器（顶部快捷栏 + 全宽内容区 + 右侧辅助工具栏） -->
    <div class="doctor-shell-body">
      <!-- 顶部快捷与面包屑栏 -->
      <header class="doctor-topbar">
        <div class="topbar-left">
          <button
            type="button"
            class="mobile-menu-btn"
            aria-label="打开导航菜单"
            @click="isMobileDrawerOpen = true"
          >
            <el-icon><Menu /></el-icon>
          </button>

          <div class="topbar-breadcrumbs">
            <span class="crumb-root">专病大模型协同平台</span>
            <el-icon class="crumb-sep"><ArrowRight /></el-icon>
            <span class="crumb-group">{{ currentRouteMeta.group }}</span>
            <template v-if="currentRouteMeta.parentTitle">
              <el-icon class="crumb-sep"><ArrowRight /></el-icon>
              <router-link :to="currentRouteMeta.parentPath" class="crumb-link">
                {{ currentRouteMeta.parentTitle }}
              </router-link>
            </template>
            <el-icon class="crumb-sep"><ArrowRight /></el-icon>
            <h1 class="crumb-current">{{ currentRouteMeta.title }}</h1>
          </div>
        </div>

        <div class="topbar-right">
          <div class="topbar-quick-links">
            <button
              type="button"
              class="quick-chip"
              :class="{ 'is-active': currentPath.startsWith('/doctor/queue') }"
              @click="navigateTo('/doctor/queue')"
            >
              <el-icon><List /></el-icon>
              <span>待办队列</span>
            </button>
            <button
              type="button"
              class="quick-chip"
              :class="{ 'is-active': currentPath.startsWith('/doctor/data-center') }"
              @click="navigateTo('/doctor/data-center')"
            >
              <el-icon><DataLine /></el-icon>
              <span>数据中心</span>
            </button>
          </div>

          <button
            type="button"
            class="rail-toggle-btn"
            data-testid="toggle-right-panel"
            :class="{ active: isRightPanelOpen }"
            :title="isRightPanelOpen ? '收起临床辅助侧栏' : '展开临床辅助侧栏'"
            @click="toggleRightPanel"
          >
            <el-icon><Opportunity /></el-icon>
            <span class="rail-toggle-text">临床助手栏</span>
          </button>

          <div class="user-profile">
            <div class="user-info">
              <div class="user-avatar">
                <el-icon><UserFilled /></el-icon>
              </div>
              <div class="user-meta">
                <span class="user-name">{{ doctorName }}</span>
                <span class="user-role-sub">主治医师 · {{ doctorActorId }}</span>
              </div>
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
        </div>
      </header>

      <!-- 中央全宽内容容器 + 右侧双栏辅助区 -->
      <div class="doctor-workspace-row">
        <main class="doctor-main">
          <router-view />
        </main>

        <!-- 右侧辅助工具侧栏（桌面端可展开/收起） -->
        <aside
          class="doctor-right-sidebar"
          :class="{ expanded: isRightPanelOpen }"
          aria-label="临床辅助工具栏"
        >
          <!-- 窄轨图标模式 -->
          <div v-if="!isRightPanelOpen" class="right-rail-strip">
            <button
              type="button"
              class="rail-icon-btn"
              title="快速检索患者档案"
              @click="openRightPanelSection"
            >
              <el-icon><Search /></el-icon>
            </button>
            <button
              type="button"
              class="rail-icon-btn"
              title="当前工作区指引"
              @click="openRightPanelSection"
            >
              <el-icon><Guide /></el-icon>
            </button>
            <button
              type="button"
              class="rail-icon-btn"
              title="值班与系统状态"
              @click="openRightPanelSection"
            >
              <el-icon><InfoFilled /></el-icon>
            </button>
          </div>

          <!-- 展开面板模式 -->
          <div v-else class="right-panel-content">
            <div class="right-panel-header">
              <div class="right-panel-title">
                <el-icon><Opportunity /></el-icon>
                <span>临床工作台助手</span>
              </div>
              <button
                type="button"
                class="right-panel-close"
                aria-label="收起助手栏"
                @click="toggleRightPanel"
              >
                <el-icon><Close /></el-icon>
              </button>
            </div>

            <div class="right-panel-body">
              <section class="helper-card">
                <div class="helper-card-title">当前视图说明</div>
                <div class="helper-view-name">{{ currentRouteMeta.title }}</div>
                <p class="helper-view-desc">{{ currentRouteMeta.subtitle }}</p>
              </section>

              <section class="helper-card">
                <div class="helper-card-title">患者 360° 直达</div>
                <form class="quick-jump-form" @submit.prevent="handleQuickPatientJump">
                  <el-input
                    v-model="quickPatientId"
                    size="small"
                    placeholder="输入患者 ID（如 1）"
                    clearable
                  />
                  <el-button type="primary" size="small" native-type="submit">
                    直达
                  </el-button>
                </form>
                <div class="quick-patient-pills">
                  <button
                    type="button"
                    class="pill-link"
                    @click="navigateTo('/doctor/patients/1')"
                  >
                    示例档案 #1
                  </button>
                  <button
                    type="button"
                    class="pill-link"
                    @click="navigateTo('/doctor/patients/2')"
                  >
                    示例档案 #2
                  </button>
                </div>
              </section>

              <section class="helper-card">
                <div class="helper-card-title">协同工作流快捷跳转</div>
                <div class="workflow-steps">
                  <button type="button" class="workflow-btn" @click="navigateTo('/doctor/queue')">
                    <span class="step-index">1</span>
                    <span>预警处置与队列审核</span>
                  </button>
                  <button type="button" class="workflow-btn" @click="navigateTo('/doctor/data-center')">
                    <span class="step-index">2</span>
                    <span>数据治理与质量评估</span>
                  </button>
                  <button type="button" class="workflow-btn" @click="navigateTo('/doctor/knowledge')">
                    <span class="step-index">3</span>
                    <span>指南审校与知识入库</span>
                  </button>
                  <button type="button" class="workflow-btn" @click="navigateTo('/doctor/research')">
                    <span class="step-index">4</span>
                    <span>科研队列筛选与导出</span>
                  </button>
                </div>
              </section>
            </div>
          </div>
        </aside>
      </div>
    </div>
  </div>
</template>

<style scoped>
.doctor-layout {
  min-height: 100vh;
  display: flex;
  background-color: var(--bg);
  color: var(--text);
}

/* ==================== 左侧导航栏 ==================== */
.doctor-sidebar {
  width: var(--sidebar-width);
  flex-shrink: 0;
  background: var(--surface);
  border-right: 1px solid var(--border);
  display: flex;
  flex-direction: column;
  position: sticky;
  top: 0;
  height: 100vh;
  z-index: 30;
  transition: width 0.22s cubic-bezier(0.4, 0, 0.2, 1);
  box-shadow: var(--shadow-xs);
}

.doctor-layout.sidebar-collapsed .doctor-sidebar {
  width: var(--sidebar-collapsed-width);
}

.sidebar-brand {
  height: var(--topbar-height);
  padding: 0 16px;
  display: flex;
  align-items: center;
  gap: 12px;
  border-bottom: 1px solid var(--border);
}

.doctor-layout.sidebar-collapsed .sidebar-brand {
  justify-content: center;
  padding: 0 12px;
}

.brand-mark {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  background: linear-gradient(135deg, var(--primary) 0%, #0369a1 100%);
  color: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  box-shadow: 0 4px 10px rgba(2, 132, 199, 0.25);
}

.brand-copy {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.brand-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--text);
  line-height: 1.2;
  white-space: nowrap;
}

.brand-sub {
  font-size: 11px;
  color: var(--text-muted);
  letter-spacing: 0.03em;
  white-space: nowrap;
}

.mobile-close-btn {
  display: none;
  margin-left: auto;
  width: 30px;
  height: 30px;
  border-radius: var(--radius-sm);
  background: var(--surface-hover);
  color: var(--text-secondary);
  align-items: center;
  justify-content: center;
}

.doctor-nav {
  flex: 1;
  overflow-y: auto;
  padding: 16px 10px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.nav-group {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.nav-group-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--text-subtle);
  text-transform: uppercase;
  letter-spacing: 0.06em;
  padding: 0 12px 6px;
}

.nav-group-divider {
  height: 1px;
  background: var(--border);
  margin: 4px 10px 6px;
}

.nav-link {
  position: relative;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 12px;
  border-radius: var(--radius-md);
  color: var(--text-secondary);
  transition: all 0.18s ease;
  text-decoration: none;
}

.doctor-layout.sidebar-collapsed .nav-link {
  justify-content: center;
  padding: 12px 0;
}

.nav-link:hover {
  background-color: var(--surface-hover);
  color: var(--primary);
}

.nav-link.active,
.nav-link.router-link-active {
  background-color: var(--primary-subtle);
  color: var(--primary-hover);
}

.nav-link.active::before,
.nav-link.router-link-active::before {
  content: "";
  position: absolute;
  left: 0;
  top: 8px;
  bottom: 8px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background-color: var(--primary);
}

.nav-icon {
  font-size: 18px;
  flex-shrink: 0;
}

.nav-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.nav-label {
  font-size: 13.5px;
  font-weight: 600;
  line-height: 1.3;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.nav-desc {
  font-size: 11px;
  color: var(--text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.nav-link.active .nav-desc,
.nav-link.router-link-active .nav-desc {
  color: var(--primary);
  opacity: 0.85;
}

.sidebar-footer {
  padding: 12px;
  border-top: 1px solid var(--border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.doctor-layout.sidebar-collapsed .sidebar-footer {
  flex-direction: column;
  gap: 10px;
}

.engine-status {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  border-radius: 999px;
  background: var(--accent-emerald-light);
  color: var(--accent-emerald);
  font-size: 12px;
  font-weight: 600;
}

.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--success);
  box-shadow: 0 0 0 3px rgba(16, 185, 129, 0.2);
  flex-shrink: 0;
}

.collapse-btn {
  width: 32px;
  height: 32px;
  border-radius: var(--radius-sm);
  background: var(--surface-muted);
  border: 1px solid var(--border);
  color: var(--text-secondary);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.collapse-btn:hover {
  background: var(--surface-hover);
  color: var(--primary);
  border-color: var(--primary-light);
}

/* ==================== 右侧主工作壳 ==================== */
.doctor-shell-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.doctor-topbar {
  height: var(--topbar-height);
  background: rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(8px);
  border-bottom: 1px solid var(--border);
  padding: 0 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  position: sticky;
  top: 0;
  z-index: 20;
}

.topbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.mobile-menu-btn {
  display: none;
  width: 34px;
  height: 34px;
  border-radius: var(--radius-sm);
  background: var(--surface-muted);
  border: 1px solid var(--border);
  color: var(--text-secondary);
  align-items: center;
  justify-content: center;
}

.topbar-breadcrumbs {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  flex-wrap: wrap;
}

.crumb-root {
  font-size: 12.5px;
  color: var(--text-subtle);
  font-weight: 500;
}

.crumb-group {
  font-size: 12.5px;
  color: var(--text-muted);
  font-weight: 500;
}

.crumb-link {
  font-size: 12.5px;
  color: var(--primary);
  font-weight: 500;
}

.crumb-link:hover {
  text-decoration: underline;
}

.crumb-sep {
  font-size: 12px;
  color: var(--text-subtle);
}

.crumb-current {
  font-size: 14.5px;
  font-weight: 700;
  color: var(--text);
  white-space: nowrap;
}

.topbar-right {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.topbar-quick-links {
  display: flex;
  align-items: center;
  gap: 6px;
}

.quick-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border-radius: 999px;
  background: var(--surface-muted);
  border: 1px solid var(--border);
  color: var(--text-secondary);
  font-size: 12px;
  font-weight: 500;
}

.quick-chip:hover {
  background: var(--surface-hover);
  color: var(--primary);
  border-color: var(--primary-light);
}

.quick-chip.is-active {
  background: var(--primary-subtle);
  color: var(--primary-hover);
  border-color: var(--primary-light);
}

.rail-toggle-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 11px;
  border-radius: var(--radius-sm);
  background: var(--surface-muted);
  border: 1px solid var(--border);
  color: var(--text-secondary);
  font-size: 12.5px;
  font-weight: 500;
}

.rail-toggle-btn:hover,
.rail-toggle-btn.active {
  background: var(--primary-subtle);
  color: var(--primary-hover);
  border-color: var(--primary-light);
}

.user-profile {
  display: flex;
  align-items: center;
  gap: 12px;
  padding-left: 12px;
  border-left: 1px solid var(--border);
}

.user-info {
  display: flex;
  align-items: center;
  gap: 8px;
}

.user-avatar {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: var(--primary-light);
  color: var(--primary);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
}

.user-meta {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
}

.user-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
}

.user-role-sub {
  font-size: 11px;
  color: var(--text-muted);
}

/* ==================== 中央全宽内容区 + 右侧辅助侧栏 ==================== */
.doctor-workspace-row {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: stretch;
}

.doctor-main {
  flex: 1;
  min-width: 0;
  width: 100%;
  padding: 20px 24px 32px;
}

.doctor-right-sidebar {
  width: var(--right-rail-width);
  flex-shrink: 0;
  background: var(--surface);
  border-left: 1px solid var(--border);
  transition: width 0.22s cubic-bezier(0.4, 0, 0.2, 1);
  display: flex;
  flex-direction: column;
}

.doctor-right-sidebar.expanded {
  width: var(--right-panel-width);
}

.right-rail-strip {
  padding: 14px 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  position: sticky;
  top: var(--topbar-height);
}

.rail-icon-btn {
  width: 34px;
  height: 34px;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-muted);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
}

.rail-icon-btn:hover {
  background: var(--primary-subtle);
  color: var(--primary);
}

.right-panel-content {
  position: sticky;
  top: var(--topbar-height);
  height: calc(100vh - var(--topbar-height));
  display: flex;
  flex-direction: column;
  overflow-y: auto;
}

.right-panel-header {
  padding: 14px 16px;
  border-bottom: 1px solid var(--border);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.right-panel-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13.5px;
  font-weight: 700;
  color: var(--text);
}

.right-panel-close {
  width: 26px;
  height: 26px;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-muted);
  display: flex;
  align-items: center;
  justify-content: center;
}

.right-panel-close:hover {
  background: var(--surface-hover);
  color: var(--text);
}

.right-panel-body {
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.helper-card {
  background: var(--surface-muted);
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  padding: 12px;
}

.helper-card-title {
  font-size: 11px;
  font-weight: 700;
  color: var(--text-subtle);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 8px;
}

.helper-view-name {
  font-size: 14px;
  font-weight: 700;
  color: var(--text);
  margin-bottom: 4px;
}

.helper-view-desc {
  font-size: 12px;
  color: var(--text-muted);
  line-height: 1.5;
}

.quick-jump-form {
  display: flex;
  gap: 6px;
  margin-bottom: 8px;
}

.quick-patient-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.pill-link {
  font-size: 11.5px;
  padding: 3px 9px;
  border-radius: 999px;
  background: var(--surface);
  border: 1px solid var(--border);
  color: var(--primary);
}

.pill-link:hover {
  background: var(--primary-subtle);
  border-color: var(--primary-light);
}

.workflow-steps {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.workflow-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  text-align: left;
  padding: 7px 9px;
  border-radius: var(--radius-sm);
  background: var(--surface);
  border: 1px solid var(--border);
  color: var(--text-secondary);
  font-size: 12.5px;
  font-weight: 500;
}

.workflow-btn:hover {
  background: var(--primary-subtle);
  color: var(--primary-hover);
  border-color: var(--primary-light);
}

.step-index {
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--primary-light);
  color: var(--primary-hover);
  font-size: 11px;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.mobile-backdrop {
  display: none;
}

/* ==================== 响应式断点 ==================== */
@media (max-width: 1199px) {
  .topbar-quick-links {
    display: none;
  }
}

@media (max-width: 960px) {
  .mobile-backdrop {
    display: block;
    position: fixed;
    inset: 0;
    background: rgba(15, 23, 42, 0.45);
    z-index: 35;
  }

  .doctor-sidebar {
    position: fixed;
    left: 0;
    top: 0;
    bottom: 0;
    transform: translateX(-100%);
    transition: transform 0.24s ease;
    z-index: 40;
    width: var(--sidebar-width) !important;
  }

  .doctor-sidebar.mobile-open {
    transform: translateX(0);
  }

  .mobile-close-btn,
  .mobile-menu-btn {
    display: inline-flex;
  }

  .collapse-btn,
  .crumb-root,
  .crumb-group,
  .crumb-sep:first-of-type {
    display: none;
  }

  .doctor-right-sidebar {
    display: none;
  }

  .rail-toggle-btn {
    display: none;
  }

  .doctor-main {
    padding: 16px;
  }
}

@media (max-width: 640px) {
  .doctor-topbar {
    padding: 0 12px;
  }

  .user-meta {
    display: none;
  }

  .user-profile {
    padding-left: 8px;
    gap: 8px;
  }
}
</style>
