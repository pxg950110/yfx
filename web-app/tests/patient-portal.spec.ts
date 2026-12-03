import { describe, it, expect, vi, beforeEach } from "vitest";
import { mount, flushPromises } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory } from "vue-router";
import { createAppRouter } from "@/router";
import PatientChatView from "@/views/patient/PatientChatView.vue";
import PatientHomeView from "@/views/patient/PatientHomeView.vue";
import PatientLayout from "@/layouts/PatientLayout.vue";
import { parseNaturalLanguageMetric } from "@/utils/metricParser";
import { clinicalApi } from "@/api/clinical";
import { aiApi } from "@/api/ai";
import { useAuthStore } from "@/stores/auth";

describe("parseNaturalLanguageMetric", () => {
  it("parses fasting glucose correctly", () => {
    const res = parseNaturalLanguageMetric("今早空腹血糖 7.8");
    expect(res).not.toBeNull();
    expect(res?.metricCode).toBe("fasting_glucose");
    expect(res?.value).toBe(7.8);
    expect(res?.unit).toBe("mmol/L");
  });

  it("parses postprandial glucose correctly", () => {
    const res = parseNaturalLanguageMetric("餐后血糖 9.6");
    expect(res).not.toBeNull();
    expect(res?.metricCode).toBe("postprandial_glucose");
    expect(res?.value).toBe(9.6);
    expect(res?.unit).toBe("mmol/L");
  });

  it("parses HbA1c correctly", () => {
    const res = parseNaturalLanguageMetric("糖化 7.2");
    expect(res).not.toBeNull();
    expect(res?.metricCode).toBe("hba1c");
    expect(res?.value).toBe(7.2);
    expect(res?.unit).toBe("%");
  });

  it("parses blood pressure correctly", () => {
    const res = parseNaturalLanguageMetric("血压 135/85");
    expect(res).not.toBeNull();
    expect(res?.metricCode).toBe("sbp");
    expect(res?.value).toBe(135);
    expect(res?.unit).toBe("mmHg");
    expect(res?.secondary?.metricCode).toBe("dbp");
    expect(res?.secondary?.value).toBe(85);
  });

  it("parses isolated systolic blood pressure correctly", () => {
    const res = parseNaturalLanguageMetric("收缩压 142");
    expect(res).not.toBeNull();
    expect(res?.metricCode).toBe("sbp");
    expect(res?.value).toBe(142);
    expect(res?.unit).toBe("mmHg");
  });

  it("parses '餐后2h' glucose correctly without extracting '2' as the value", () => {
    const res = parseNaturalLanguageMetric("餐后2h血糖 8.5");
    expect(res).not.toBeNull();
    expect(res?.metricCode).toBe("postprandial_glucose");
    expect(res?.value).toBe(8.5);
    expect(res?.unit).toBe("mmol/L");
  });

  it("parses blood pressure correctly even when preceded by date slash", () => {
    const res = parseNaturalLanguageMetric("2026/11/29 血压 135/85");
    expect(res).not.toBeNull();
    expect(res?.metricCode).toBe("sbp");
    expect(res?.value).toBe(135);
    expect(res?.unit).toBe("mmHg");
    expect(res?.secondary?.metricCode).toBe("dbp");
    expect(res?.secondary?.value).toBe(85);
  });

  it("returns null for non-metric chit-chat", () => {
    const res = parseNaturalLanguageMetric("今天天气真好，想出去散步");
    expect(res).toBeNull();
  });
});

describe("PatientChatView safety & confirmation flow", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    useAuthStore().loginAsPatient("7", "王患者");
    vi.restoreAllMocks();
  });

  it("requires explicit confirmation before committing natural-language metric", async () => {
    const recordSpy = vi.spyOn(clinicalApi, "recordDirectMetric").mockResolvedValue({
      id: 99,
      patientId: 7,
      diseaseId: 1,
      metricCode: "fasting_glucose",
      valueNum: 7.8,
      unit: "mmol/L",
      measuredAt: "2026-11-29T08:00:00",
      rawEventId: null,
      contextTagsJson: "{}",
      source: "PATIENT_DIRECT",
      processedBy: "PATIENT",
      dedupKey: "DEDUP-99",
      createdAt: "2026-11-29T08:00:00",
    });
    vi.spyOn(aiApi, "createAgentRun").mockResolvedValue({ id: 50, status: "ENQUEUED", short_circuited: false });
    vi.spyOn(aiApi, "getAgentRun").mockResolvedValue({
      id: 50,
      status: "COMPLETED",
      role_profile: "PATIENT_COMPANION",
      final_output: "已记录，请继续观察。",
      events: [],
    });

    const wrapper = mount(PatientChatView);
    await wrapper.find('[data-testid="patient-chat-input"]').setValue("今早空腹血糖 7.8");
    await wrapper.find('[data-testid="patient-chat-send"]').trigger("click");
    await flushPromises();

    // Must NOT commit automatically before user clicks confirm
    expect(recordSpy).not.toHaveBeenCalled();
    expect(wrapper.find('[data-testid="confirm-metric-card"]').exists()).toBe(true);

    await wrapper.find('[data-testid="confirm-metric-submit"]').trigger("click");
    await flushPromises();
    expect(recordSpy).toHaveBeenCalledTimes(1);
    expect(recordSpy.mock.calls[0][0].value).toBe(7.8);
  });

  it("displays red emergency banner when safety guardrail short-circuits", async () => {
    vi.spyOn(aiApi, "createAgentRun").mockResolvedValue({
      id: 51,
      status: "COMPLETED",
      short_circuited: true,
      final_output: "【紧急医疗警示】请立即拨打120或前往急诊！",
    });

    const wrapper = mount(PatientChatView);
    await wrapper.find('[data-testid="patient-chat-input"]').setValue("胸痛压榨感，出大汗");
    await wrapper.find('[data-testid="patient-chat-send"]').trigger("click");
    await flushPromises();

    const alertBanner = wrapper.find('[data-testid="emergency-banner"]');
    expect(alertBanner.exists()).toBe(true);
    expect(alertBanner.attributes("role")).toBe("alert");
    expect(alertBanner.text()).toContain("120");
  });

  it("prevents duplicate submissions with lock when confirm button is clicked rapidly", async () => {
    let resolveRecord: ((val: any) => void) | null = null;
    const delayedPromise = new Promise((resolve) => {
      resolveRecord = resolve;
    });
    const recordSpy = vi.spyOn(clinicalApi, "recordDirectMetric").mockImplementation(() => delayedPromise as any);
    vi.spyOn(aiApi, "createAgentRun").mockResolvedValue({ id: 52, status: "COMPLETED", short_circuited: false, final_output: "请记录。" });

    const wrapper = mount(PatientChatView);
    await wrapper.find('[data-testid="patient-chat-input"]').setValue("空腹血糖 7.8");
    await wrapper.find('[data-testid="patient-chat-send"]').trigger("click");
    await flushPromises();

    const submitBtn = wrapper.find('[data-testid="confirm-metric-submit"]');
    expect(submitBtn.exists()).toBe(true);

    // Click twice rapidly before the first request resolves
    await submitBtn.trigger("click");
    await submitBtn.trigger("click");

    expect(recordSpy).toHaveBeenCalledTimes(1);

    // Resolve the inflight request
    resolveRecord!({
      id: 101,
      patientId: 7,
      diseaseId: 1,
      metricCode: "fasting_glucose",
      valueNum: 7.8,
      unit: "mmol/L",
      measuredAt: "2026-11-29T08:00:00",
      rawEventId: null,
      contextTagsJson: "{}",
      source: "PATIENT_DIRECT",
      processedBy: "PATIENT",
      dedupKey: "DEDUP-101",
      createdAt: "2026-11-29T08:00:00",
    });
    await flushPromises();
    expect(recordSpy).toHaveBeenCalledTimes(1);
  });

  it("accumulates incremental SSE text and status frames into a single companion message bubble", async () => {
    vi.spyOn(aiApi, "createAgentRun").mockResolvedValue({ id: 60, status: "ENQUEUED", short_circuited: false });
    vi.spyOn(aiApi, "streamAgentRun").mockImplementation(async (_runId, onFrame) => {
      onFrame({ event: "text", data: { text: "根据您的血糖数据，" } });
      onFrame({ event: "text", data: { text: "建议今晚适当散步。" } });
      onFrame({ event: "status", data: { status: "COMPLETED", final_output: "根据您的血糖数据，建议今晚适当散步30分钟。" } });
    });

    const wrapper = mount(PatientChatView);
    await wrapper.find('[data-testid="patient-chat-input"]').setValue("医生我今天吃多了怎么办");
    await wrapper.find('[data-testid="patient-chat-send"]').trigger("click");
    await flushPromises();

    const companionBubbles = wrapper.findAll(".message-companion .message-bubble");
    // Initial welcome bubble + 1 streaming response bubble
    expect(companionBubbles.length).toBe(2);
    expect(companionBubbles[1].text()).toBe("根据您的血糖数据，建议今晚适当散步30分钟。");
  });
});

describe("PatientHomeView & PatientLayout", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    useAuthStore().loginAsPatient("7", "王患者");
    vi.restoreAllMocks();
    vi.spyOn(clinicalApi, "listPatientMetrics").mockResolvedValue([]);
    vi.spyOn(clinicalApi, "listPatientEnrollments").mockResolvedValue([]);
    vi.spyOn(clinicalApi, "listDiseases").mockResolvedValue([]);
  });

  it("displays approved doctor interventions and allows quick form check-in", async () => {
    const listInterventionsSpy = vi.spyOn(clinicalApi, "listInterventions").mockResolvedValue([
      {
        id: 12,
        patientId: 7,
        diseaseId: 1,
        sourceRunId: "RUN-1",
        draftType: "DIET_PRESCRIPTION",
        contentJson: JSON.stringify({
          title: "糖尿病饮食控糖建议",
          text: "每日主食控制在200g以内，建议粗细搭配，多食用绿叶蔬菜。",
        }),
        citationsJson: "[]",
        status: "APPROVED",
        reviewedBy: "DOC-1",
        reviewedAt: "2026-11-28T10:00:00",
        createdAt: "2026-11-28T09:00:00",
      },
    ]);

    const recordSpy = vi.spyOn(clinicalApi, "recordDirectMetric").mockResolvedValue({
      id: 100,
      patientId: 7,
      diseaseId: 1,
      metricCode: "fasting_glucose",
      valueNum: 6.5,
      unit: "mmol/L",
      measuredAt: "2026-11-29T08:30:00",
      rawEventId: null,
      contextTagsJson: "{}",
      source: "PATIENT_DIRECT",
      processedBy: "PATIENT",
      dedupKey: "DEDUP-100",
      createdAt: "2026-11-29T08:30:00",
    });

    const router = createAppRouter(createMemoryHistory());
    const wrapper = mount(PatientHomeView, {
      global: {
        plugins: [router],
      },
    });
    await flushPromises();

    expect(listInterventionsSpy).toHaveBeenCalledWith(7, "PATIENT", "7", "APPROVED");
    expect(wrapper.text()).toContain("糖尿病饮食控糖建议");
    expect(wrapper.text()).toContain("每日主食控制在200g以内");

    // Quick form check-in
    const quickInput = wrapper.find('[data-testid="quick-metric-input"]');
    if (quickInput.find("input").exists()) {
      await quickInput.find("input").setValue("6.5");
    } else {
      await quickInput.setValue("6.5");
    }
    await wrapper.find('[data-testid="quick-metric-submit"]').trigger("click");
    await flushPromises();

    expect(recordSpy).toHaveBeenCalledTimes(1);
    expect(recordSpy.mock.calls[0][0].value).toBe(6.5);
  });

  it("routes sbp to HTN and fasting_glucose to T2DM dynamically during check-in", async () => {
    vi.spyOn(clinicalApi, "listInterventions").mockResolvedValue([]);
    const recordSpy = vi.spyOn(clinicalApi, "recordDirectMetric").mockResolvedValue({
      id: 102,
      patientId: 7,
      diseaseId: 2,
      metricCode: "sbp",
      valueNum: 135,
      unit: "mmHg",
      measuredAt: "2026-11-29T09:00:00",
      rawEventId: null,
      contextTagsJson: "{}",
      source: "PATIENT_DIRECT",
      processedBy: "PATIENT",
      dedupKey: "DEDUP-102",
      createdAt: "2026-11-29T09:00:00",
    });

    const router = createAppRouter(createMemoryHistory());
    const wrapper = mount(PatientHomeView, {
      global: {
        plugins: [router],
      },
    });
    await flushPromises();

    // Select sbp
    const select = wrapper.findComponent('[data-testid="quick-metric-select"]');
    if (select.exists()) {
      await select.setValue("sbp");
    }
    const quickInput = wrapper.find('[data-testid="quick-metric-input"]');
    if (quickInput.find("input").exists()) {
      await quickInput.find("input").setValue("135");
    } else {
      await quickInput.setValue("135");
    }
    await wrapper.find('[data-testid="quick-metric-submit"]').trigger("click");
    await flushPromises();

    expect(recordSpy).toHaveBeenCalledTimes(1);
    expect(recordSpy.mock.calls[0][0].diseaseCode).toBe("HTN");
    expect(recordSpy.mock.calls[0][0].metricCode).toBe("sbp");
    expect(recordSpy.mock.calls[0][0].value).toBe(135);
  });

  it("routes egfr and uacr to CKD dynamically during check-in and via inferDiseaseCode", async () => {
    vi.spyOn(clinicalApi, "listInterventions").mockResolvedValue([]);
    const recordSpy = vi.spyOn(clinicalApi, "recordDirectMetric").mockResolvedValue({
      id: 103,
      patientId: 7,
      diseaseId: 3,
      metricCode: "egfr",
      valueNum: 24,
      unit: "mL/min/1.73m²",
      measuredAt: "2026-11-29T09:00:00",
      rawEventId: null,
      contextTagsJson: "{}",
      source: "PATIENT_DIRECT",
      processedBy: "PATIENT",
      dedupKey: "DEDUP-103",
      createdAt: "2026-11-29T09:00:00",
    });

    const router = createAppRouter(createMemoryHistory());
    const wrapper = mount(PatientHomeView, {
      global: {
        plugins: [router],
      },
    });
    await flushPromises();

    // Verify helper methods recognize CKD
    expect((wrapper.vm as any).inferDiseaseCode("egfr")).toBe("CKD");
    expect((wrapper.vm as any).inferDiseaseCode("uacr")).toBe("CKD");
    expect((wrapper.vm as any).resolveDiseaseCode("egfr")).toBe("CKD");

    // Select egfr and submit check-in
    const select = wrapper.findComponent('[data-testid="quick-metric-select"]');
    if (select.exists()) {
      await select.setValue("egfr");
    }
    const quickInput = wrapper.find('[data-testid="quick-metric-input"]');
    if (quickInput.find("input").exists()) {
      await quickInput.find("input").setValue("24");
    } else {
      await quickInput.setValue("24");
    }
    await wrapper.find('[data-testid="quick-metric-submit"]').trigger("click");
    await flushPromises();

    expect(recordSpy).toHaveBeenCalledTimes(1);
    expect(recordSpy.mock.calls[0][0].diseaseCode).toBe("CKD");
    expect(recordSpy.mock.calls[0][0].metricCode).toBe("egfr");
    expect(recordSpy.mock.calls[0][0].value).toBe(24);
  });

  it("renders PatientLayout with responsive navigation, patient identity, and logout", async () => {
    const router = createAppRouter(createMemoryHistory());
    await router.push("/patient/home");
    await router.isReady();

    const wrapper = mount(PatientLayout, {
      global: {
        plugins: [router],
        stubs: {
          RouterView: { template: '<div class="test-router-view">Content</div>' },
          RouterLink: { template: '<a :href="to"><slot /></a>', props: ["to"] },
        },
      },
    });

    expect(wrapper.find(".patient-layout").exists()).toBe(true);
    expect(wrapper.find('[data-testid="nav-home"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="nav-chat"]').exists()).toBe(true);
    expect(wrapper.text()).toContain("王患者");

    const logoutBtn = wrapper.find('[data-testid="logout-btn"]');
    expect(logoutBtn.exists()).toBe(true);
    await logoutBtn.trigger("click");
    expect(useAuthStore().isAuthenticated).toBe(false);
  });
});
