import { describe, it, expect, beforeEach } from "vitest";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory } from "vue-router";
import { useAuthStore } from "@/stores/auth";
import { createAppRouter } from "@/router";

describe("Role-guarded router", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
  });

  it("redirects PATIENT away from /doctor/* to /patient/home", async () => {
    const auth = useAuthStore();
    auth.loginAsPatient("1", "张患者");
    const router = createAppRouter(createMemoryHistory());
    await router.push("/doctor/queue");
    await router.isReady();
    expect(router.currentRoute.value.path).toBe("/patient/home");
  });

  it("allows DOCTOR into /doctor/queue", async () => {
    const auth = useAuthStore();
    auth.loginAsDoctor("DOC-1", "李医生");
    const router = createAppRouter(createMemoryHistory());
    await router.push("/doctor/queue");
    await router.isReady();
    expect(router.currentRoute.value.path).toBe("/doctor/queue");
  });

  it("redirects unauthenticated users to /login", async () => {
    const router = createAppRouter(createMemoryHistory());
    await router.push("/doctor/queue");
    await router.isReady();
    expect(router.currentRoute.value.path).toBe("/login");
  });

  it("redirects DOCTOR away from /patient/* to /doctor/queue", async () => {
    const auth = useAuthStore();
    auth.loginAsDoctor("DOC-1", "李医生");
    const router = createAppRouter(createMemoryHistory());
    await router.push("/patient/home");
    await router.isReady();
    expect(router.currentRoute.value.path).toBe("/doctor/queue");
  });

  it("allows PATIENT into /patient/home", async () => {
    const auth = useAuthStore();
    auth.loginAsPatient("1", "张患者");
    const router = createAppRouter(createMemoryHistory());
    await router.push("/patient/home");
    await router.isReady();
    expect(router.currentRoute.value.path).toBe("/patient/home");
  });

  it("redirects root / to /login when unauthenticated", async () => {
    const router = createAppRouter(createMemoryHistory());
    await router.push("/");
    await router.isReady();
    expect(router.currentRoute.value.path).toBe("/login");
  });

  it("handles logout properly and resets state", () => {
    const auth = useAuthStore();
    auth.loginAsDoctor("DOC-1", "李医生");
    expect(auth.isAuthenticated).toBe(true);
    auth.logout();
    expect(auth.isAuthenticated).toBe(false);
    expect(auth.role).toBeNull();
    expect(auth.actorId).toBe("");
  });
});
