import { createRouter, createWebHistory, type RouterHistory, type RouteRecordRaw } from "vue-router";
import { useAuthStore } from "@/stores/auth";

export const routes: RouteRecordRaw[] = [
  { path: "/", redirect: "/login" },
  {
    path: "/login",
    meta: { title: "统一登录入口" },
    component: () => import("@/views/LoginView.vue"),
  },
  {
    path: "/doctor",
    meta: { role: "DOCTOR", title: "医生工作台" },
    component: () => import("@/layouts/DoctorLayout.vue"),
    children: [
      { path: "", redirect: "/doctor/queue" },
      {
        path: "queue",
        meta: { title: "患者队列与审核", group: "临床诊疗", subtitle: "预警处置、入组筛查与提取复核" },
        component: () => import("@/views/doctor/DoctorQueueView.vue"),
      },
      {
        path: "patients/:id",
        meta: {
          title: "患者 360° 全景档案",
          group: "临床诊疗",
          parentTitle: "患者队列与审核",
          parentPath: "/doctor/queue",
          subtitle: "多维指标趋势、全量病历档案与 AI Copilot 辅助",
        },
        component: () => import("@/views/doctor/Patient360View.vue"),
      },
      {
        path: "data-center",
        meta: { title: "AI 数据中心", group: "临床诊疗", subtitle: "数据质量治理、连接器采集与合成数据工厂" },
        component: () => import("@/views/doctor/DataCenterView.vue"),
      },
      {
        path: "knowledge",
        meta: { title: "专病知识中心", group: "知识与科研", subtitle: "指南文献审校、冲突裁决与订阅同步" },
        component: () => import("@/views/doctor/KnowledgeCenterView.vue"),
      },
      {
        path: "research",
        meta: { title: "科研工作空间", group: "知识与科研", subtitle: "队列筛选、脱敏特征导出与统计分析" },
        component: () => import("@/views/doctor/ResearchWorkspaceView.vue"),
      },
      {
        path: "config",
        meta: { title: "病种指标配置", group: "知识与科研", subtitle: "专病模板、核心指标阈值与随访规则" },
        component: () => import("@/views/doctor/DiseaseConfigView.vue"),
      },
    ],
  },
  {
    path: "/patient",
    meta: { role: "PATIENT", title: "患者随访门户" },
    component: () => import("@/layouts/PatientLayout.vue"),
    children: [
      { path: "", redirect: "/patient/home" },
      {
        path: "home",
        meta: { title: "随访首页", subtitle: "每日健康打卡与医嘱方案查看" },
        component: () => import("@/views/patient/PatientHomeView.vue"),
      },
      {
        path: "chat",
        meta: { title: "伴随问答", subtitle: "安全护栏守护下的智能随访咨询" },
        component: () => import("@/views/patient/PatientChatView.vue"),
      },
    ],
  },
];

/**
 * Creates the Vue Router instance with role-based navigation guards.
 *
 * @param history Optional custom router history (e.g. MemoryHistory for testing).
 * @returns Configured Vue Router instance.
 */
export function createAppRouter(history?: RouterHistory) {
  const router = createRouter({
    history: history ?? createWebHistory(),
    routes,
  });

  router.beforeEach((to) => {
    const auth = useAuthStore();
    if (to.path === "/login") {
      return true;
    }
    if (!auth.isAuthenticated) {
      return "/login";
    }
    const requiredRole = to.matched.find((r) => r.meta?.role)?.meta?.role;
    if (requiredRole && requiredRole !== auth.role) {
      return auth.role === "PATIENT" ? "/patient/home" : "/doctor/queue";
    }
    return true;
  });

  return router;
}
