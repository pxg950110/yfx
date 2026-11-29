import { createRouter, createWebHistory, type RouterHistory, type RouteRecordRaw } from "vue-router";
import { useAuthStore } from "@/stores/auth";

/**
 * Fallback stub component for routes pending full implementation.
 */
const Stub = { template: "<div>Loading</div>" };

const loadView = (path: string) => import(/* @vite-ignore */ path).catch(() => Stub);

export const routes: RouteRecordRaw[] = [
  { path: "/", redirect: "/login" },
  { path: "/login", component: () => import("@/views/LoginView.vue") },
  {
    path: "/doctor",
    meta: { role: "DOCTOR" },
    component: () => loadView("@/layouts/DoctorLayout.vue"),
    children: [
      { path: "", redirect: "/doctor/queue" },
      { path: "queue", component: () => loadView("@/views/doctor/DoctorQueueView.vue") },
      { path: "patients/:id", component: () => loadView("@/views/doctor/Patient360View.vue") },
      { path: "knowledge", component: () => loadView("@/views/doctor/KnowledgeCenterView.vue") },
      { path: "research", component: () => loadView("@/views/doctor/ResearchWorkspaceView.vue") },
      { path: "config", component: () => loadView("@/views/doctor/DiseaseConfigView.vue") },
    ],
  },
  {
    path: "/patient",
    meta: { role: "PATIENT" },
    component: () => loadView("@/layouts/PatientLayout.vue"),
    children: [
      { path: "", redirect: "/patient/home" },
      { path: "home", component: () => loadView("@/views/patient/PatientHomeView.vue") },
      { path: "chat", component: () => loadView("@/views/patient/PatientChatView.vue") },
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
