import { describe, it, expect, vi, beforeEach } from "vitest";
import { mount, flushPromises } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory } from "vue-router";
import { createAppRouter } from "@/router";
import DoctorQueueView from "@/views/doctor/DoctorQueueView.vue";
import Patient360View from "@/views/doctor/Patient360View.vue";
import CopilotDrawer from "@/components/CopilotDrawer.vue";
import MetricTrendChart from "@/components/MetricTrendChart.vue";
import DoctorLayout from "@/layouts/DoctorLayout.vue";
import { clinicalApi } from "@/api/clinical";
import { aiApi } from "@/api/ai";
import { useAuthStore } from "@/stores/auth";

describe("Doctor Workbench Suite", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    useAuthStore().loginAsDoctor("DOC-1", "李医生");
    vi.restoreAllMocks();
    vi.spyOn(clinicalApi, "listPatientMetrics").mockResolvedValue([]);
    vi.spyOn(clinicalApi, "listPatientEnrollments").mockResolvedValue([]);
    vi.spyOn(clinicalApi, "listDiseases").mockResolvedValue([]);
    vi.spyOn(clinicalApi, "getPatientDossier").mockRejectedValue(new Error("no dossier"));
  });

  describe("DoctorQueueView", () => {
    it("renders alerts, candidates, and approves enrichment review items", async () => {
      vi.spyOn(clinicalApi, "listPatients").mockResolvedValue([
        {
          id: 1,
          patientNo: "P001",
          patientPseudoId: "PSEUDO-1",
          name: "张测试",
          gender: "M",
          birthDate: "1965-01-01",
          phoneMasked: "138****0001",
          baselineJson: "{}",
          createdAt: "2026-01-01T00:00:00Z",
        },
      ]);
      vi.spyOn(clinicalApi, "listPendingAlerts").mockResolvedValue([
        {
          id: 10,
          patientId: 1,
          diseaseId: 1,
          metricRecordId: 101,
          severity: "CRITICAL",
          ruleCode: "THRESHOLD_CRITICAL",
          message: "空腹血糖异常: 17.8 mmol/L",
          status: "PENDING",
          handledBy: null,
          handledAt: null,
          createdAt: "2026-01-02T00:00:00Z",
        },
      ]);
      vi.spyOn(clinicalApi, "listCandidates").mockResolvedValue([
        {
          id: 20,
          patientId: 1,
          diseaseId: 1,
          doctorId: "DOC-1",
          customTargetsJson: "{}",
          screeningStatus: "CANDIDATE",
          screeningReason: "Matched ICD-10: E11.9",
          enrolledAt: null,
        },
      ]);
      vi.spyOn(clinicalApi, "listPendingReviews").mockResolvedValue([
        {
          id: 30,
          rawEventId: 5,
          patientId: 1,
          diseaseCode: "HTN",
          proposedPayloadJson: '{"metricCode":"sbp","value":162,"unit":"mmHg"}',
          inferredTagsJson: '["清晨高血压疑似"]',
          confidence: 0.68,
          evidenceExcerpt: "自述晨起血压162",
          reviewStatus: "PENDING",
          reviewedBy: null,
          reviewedAt: null,
          createdAt: "2026-01-02T08:00:00Z",
        },
      ]);
      const approveSpy = vi.spyOn(clinicalApi, "approveReview").mockResolvedValue({
        id: 30,
        rawEventId: 5,
        patientId: 1,
        diseaseCode: "HTN",
        proposedPayloadJson: "{}",
        inferredTagsJson: "[]",
        confidence: 0.68,
        evidenceExcerpt: "",
        reviewStatus: "ACCEPTED",
        reviewedBy: "DOC-1",
        reviewedAt: "2026-01-02T09:00:00Z",
        createdAt: "2026-01-02T08:00:00Z",
      });
      const confirmSpy = vi.spyOn(clinicalApi, "confirmEnrollment").mockResolvedValue({
        id: 20,
        patientId: 1,
        diseaseId: 1,
        doctorId: "DOC-1",
        customTargetsJson: "{}",
        screeningStatus: "ENROLLED",
        screeningReason: "Matched ICD-10: E11.9",
        enrolledAt: "2026-01-02T09:00:00Z",
      });

      const wrapper = mount(DoctorQueueView, {
        global: {
          stubs: {
            RouterLink: {
              props: ["to"],
              template: '<a :href="to"><slot /></a>',
            },
          },
        },
      });
      await flushPromises();

      expect(wrapper.text()).toContain("CRITICAL");
      expect(wrapper.text()).toContain("Matched ICD-10: E11.9");
      expect(wrapper.text()).toContain("自述晨起血压162");

      // Test confirm enrollment
      const confirmBtn = wrapper.find('[data-testid="confirm-enrollment-20"]');
      expect(confirmBtn.exists()).toBe(true);
      await confirmBtn.trigger("click");
      await flushPromises();
      expect(confirmSpy).toHaveBeenCalledWith(20, expect.anything());

      // Test approve enrichment review item
      const approveBtn = wrapper.find('[data-testid="approve-review-30"]');
      expect(approveBtn.exists()).toBe(true);
      await approveBtn.trigger("click");
      await flushPromises();
      expect(approveSpy).toHaveBeenCalledTimes(1);
      expect(approveSpy).toHaveBeenCalledWith(30, expect.objectContaining({
        reviewerId: "DOC-1",
        confirmedValue: 162,
        metricCode: "sbp",
      }));
    });
  });

  describe("Patient360View", () => {
    it("renders patient details, metric trend chart, and reviews intervention draft", async () => {
      vi.spyOn(clinicalApi, "listPatients").mockResolvedValue([
        {
          id: 1,
          patientNo: "P001",
          patientPseudoId: "PSEUDO-1",
          name: "王建国",
          gender: "M",
          birthDate: "1958-05-12",
          phoneMasked: "139****1234",
          baselineJson: JSON.stringify({ height: 172, weight: 78, smoking: "former" }),
          createdAt: "2026-01-01T00:00:00Z",
        },
      ]);
      vi.spyOn(clinicalApi, "listInterventions").mockResolvedValue([
        {
          id: 100,
          patientId: 1,
          diseaseId: 1,
          sourceRunId: "RUN-999",
          draftType: "DIET_ADJUSTMENT",
          contentJson: JSON.stringify({ title: "控糖膳食建议", text: "减少碳水摄入，监测空腹血糖" }),
          citationsJson: '["chunk:101"]',
          status: "DRAFT",
          reviewedBy: null,
          reviewedAt: null,
          createdAt: "2026-01-03T10:00:00Z",
        },
      ]);
      const reviewSpy = vi.spyOn(clinicalApi, "reviewIntervention").mockResolvedValue({
        id: 100,
        patientId: 1,
        diseaseId: 1,
        sourceRunId: "RUN-999",
        draftType: "DIET_ADJUSTMENT",
        contentJson: "{}",
        citationsJson: "[]",
        status: "APPROVED",
        reviewedBy: "DOC-1",
        reviewedAt: "2026-01-03T11:00:00Z",
        createdAt: "2026-01-03T10:00:00Z",
      });

      const router = createAppRouter(createMemoryHistory());
      await router.push("/doctor/patients/1");
      await router.isReady();

      const wrapper = mount(Patient360View, {
        global: {
          plugins: [router],
          stubs: {
            CopilotDrawer: true,
          },
        },
      });
      await flushPromises();

      expect(wrapper.text()).toContain("王建国");
      expect(wrapper.text()).toContain("P001");
      expect(wrapper.text()).toContain("控糖膳食建议");

      // Approve intervention
      const approveBtn = wrapper.find('[data-testid="approve-intervention-100"]');
      expect(approveBtn.exists()).toBe(true);
      await approveBtn.trigger("click");
      await flushPromises();
      expect(reviewSpy).toHaveBeenCalledWith(100, expect.objectContaining({
        doctorId: "DOC-1",
        approved: true,
      }));
    });

    it("renders error state when patient is not found and avoids silent fallback", async () => {
      vi.spyOn(clinicalApi, "listPatients").mockResolvedValue([
        {
          id: 1,
          patientNo: "P001",
          patientPseudoId: "PSEUDO-1",
          name: "王建国",
          gender: "M",
          birthDate: "1958-05-12",
          phoneMasked: "139****1234",
          baselineJson: "{}",
          createdAt: "2026-01-01T00:00:00Z",
        },
      ]);
      vi.spyOn(clinicalApi, "listInterventions").mockResolvedValue([]);

      const router = createAppRouter(createMemoryHistory());
      await router.push("/doctor/patients/999");
      await router.isReady();

      const wrapper = mount(Patient360View, {
        global: {
          plugins: [router],
          stubs: {
            CopilotDrawer: true,
          },
        },
      });
      await flushPromises();

      expect(wrapper.text()).toContain("未找到对应患者档案");
      expect(wrapper.text()).not.toContain("王建国");
      expect(wrapper.text()).not.toContain("P001");
    });

    it("hydrates real persisted metrics and dynamically routes blood pressure metrics to HTN on recordDirectMetric", async () => {
      vi.spyOn(clinicalApi, "listPatients").mockResolvedValue([
        {
          id: 1,
          patientNo: "P001",
          patientPseudoId: "PSEUDO-1",
          name: "王建国",
          gender: "M",
          birthDate: "1958-05-12",
          phoneMasked: "139****1234",
          baselineJson: "{}",
          createdAt: "2026-01-01T00:00:00Z",
        },
      ]);
      vi.spyOn(clinicalApi, "listInterventions").mockResolvedValue([]);
      const metricsSpy = vi.spyOn(clinicalApi, "listPatientMetrics").mockResolvedValue([
        {
          id: 501,
          patientId: 1,
          diseaseId: 2,
          rawEventId: null,
          metricCode: "sbp",
          valueNum: 138,
          unit: "mmHg",
          contextTagsJson: "{}",
          measuredAt: "2026-01-05 09:00",
          source: "MANUAL",
          processedBy: "DOCTOR",
          dedupKey: "D-501",
          createdAt: "2026-01-05T09:00:00Z",
        },
      ]);
      const enrollmentsSpy = vi.spyOn(clinicalApi, "listPatientEnrollments").mockResolvedValue([
        {
          id: 10,
          patientId: 1,
          diseaseId: 2,
          doctorId: "DOC-1",
          customTargetsJson: "{}",
          screeningStatus: "ACTIVE",
          screeningReason: "HTN diagnosis",
          enrolledAt: "2026-01-01T00:00:00Z",
        },
      ]);
      const directSpy = vi.spyOn(clinicalApi, "recordDirectMetric").mockResolvedValue({
        id: 502,
        patientId: 1,
        diseaseId: 2,
        rawEventId: null,
        metricCode: "sbp",
        valueNum: 140,
        unit: "mmHg",
        contextTagsJson: "{}",
        measuredAt: "2026-01-06 09:00",
        source: "MANUAL",
        processedBy: "DOCTOR",
        dedupKey: "D-502",
        createdAt: "2026-01-06T09:00:00Z",
      });

      const router = createAppRouter(createMemoryHistory());
      await router.push("/doctor/patients/1");
      await router.isReady();

      const wrapper = mount(Patient360View, {
        global: {
          plugins: [router],
          stubs: {
            CopilotDrawer: true,
          },
        },
      });
      await flushPromises();

      expect(metricsSpy).toHaveBeenCalledWith(1);
      expect(enrollmentsSpy).toHaveBeenCalledWith(1);

      // Record a new blood pressure metric (sbp)
      (wrapper.vm as any).newMetricCode = "sbp";
      (wrapper.vm as any).newMetricUnit = "mmHg";
      (wrapper.vm as any).newMetricValue = 140;
      await (wrapper.vm as any).handleAddMetric();
      await flushPromises();

      expect(directSpy).toHaveBeenCalledWith(expect.objectContaining({
        patientId: 1,
        diseaseCode: "HTN",
        metricCode: "sbp",
        value: 140,
      }));

      // Verify egfr and uacr routing to CKD
      expect((wrapper.vm as any).resolveDiseaseCode("egfr")).toBe("CKD");
      expect((wrapper.vm as any).resolveDiseaseCode("uacr")).toBe("CKD");
      expect((wrapper.vm as any).inferDiseaseCode("egfr")).toBe("CKD");
    });

    it("loads full dossier via getPatientDossier, switches metric chart tabs, and renders full-domain dossier tabs", async () => {
      vi.spyOn(clinicalApi, "getPatientDossier").mockResolvedValue({
        patient: {
          id: 1,
          patientNo: "P001",
          patientPseudoId: "PSEUDO-1",
          name: "王建国",
          gender: "M",
          birthDate: "1958-05-12",
          phoneMasked: "139****1234",
          baselineJson: JSON.stringify({ height: 172, weight: 78 }),
          createdAt: "2026-01-01T00:00:00Z",
        },
        quality: {
          patientId: 1,
          patientPseudoId: "PSEUDO-1",
          score: 88.5,
          baselineScore: 90.0,
          encounterScore: 85.0,
          diagnosisScore: 95.0,
          medicationScore: 80.0,
          reportScore: 90.0,
          metricScore: 91.0,
          missingDomains: [],
          evaluatedAt: "2026-01-08T00:00:00Z",
        },
        encounters: [
          {
            id: 101,
            patientId: 1,
            encounterNo: "ENC-001",
            encounterType: "OUTPATIENT",
            department: "心内科",
            attendingDoctor: "李医生",
            visitAt: "2026-01-02 09:00:00",
            dischargeAt: null,
            chiefComplaint: "头晕血压升高3天",
            rawEventId: 11,
          },
        ],
        diagnoses: [
          {
            id: 201,
            patientId: 1,
            encounterId: 101,
            icd10Code: "I10",
            diseaseName: "原发性高血压",
            diagnosisType: "MAIN",
            diagnosedAt: "2026-01-02",
            sourceStatus: "CONFIRMED",
            rawEventId: 12,
          },
        ],
        medications: [
          {
            id: 301,
            patientId: 1,
            encounterId: 101,
            drugName: "络活喜",
            genericName: "苯磺酸氨氯地平片",
            dosage: "5mg",
            frequency: "QD",
            route: "口服",
            startDate: "2026-01-02",
            endDate: null,
            status: "ACTIVE",
            rawEventId: 13,
          },
        ],
        labExamReports: [
          {
            id: 401,
            patientId: 1,
            encounterId: 101,
            reportType: "LAB",
            reportName: "生化全套",
            summaryText: "肌酐轻度升高",
            itemsJson: JSON.stringify([{ item: "Scr", value: 115, unit: "umol/L" }]),
            reportedAt: "2026-01-02 11:30:00",
            abnormalFlag: true,
            rawEventId: 14,
          },
        ],
        clinicalDocuments: [
          {
            id: 501,
            patientId: 1,
            encounterId: 101,
            docType: "OUTPATIENT_NOTE",
            title: "门诊病历记录",
            contentText: "患者主诉头晕，既往高血压病史5年。",
            structuredJson: "{}",
            authoredAt: "2026-01-02 10:00:00",
            rawEventId: 15,
          },
        ],
        metrics: [
          {
            id: 601,
            patientId: 1,
            diseaseId: 2,
            rawEventId: null,
            metricCode: "sbp",
            valueNum: 152,
            unit: "mmHg",
            contextTagsJson: "{}",
            measuredAt: "2026-01-02 09:10",
            source: "MANUAL",
            processedBy: "DOCTOR",
            dedupKey: "D-601",
            createdAt: "2026-01-02T09:10:00Z",
          },
          {
            id: 602,
            patientId: 1,
            diseaseId: 2,
            rawEventId: null,
            metricCode: "egfr",
            valueNum: 75,
            unit: "mL/min/1.73m²",
            contextTagsJson: "{}",
            measuredAt: "2026-01-02 11:40",
            source: "MANUAL",
            processedBy: "DOCTOR",
            dedupKey: "D-602",
            createdAt: "2026-01-02T11:40:00Z",
          },
        ],
        interventionDrafts: [],
      });

      const router = createAppRouter(createMemoryHistory());
      await router.push("/doctor/patients/1");
      await router.isReady();

      const wrapper = mount(Patient360View, {
        global: {
          plugins: [router],
          stubs: {
            CopilotDrawer: true,
          },
        },
      });
      await flushPromises();

      expect(wrapper.text()).toContain("王建国");
      expect(wrapper.text()).toContain("88.5");
      expect(wrapper.text()).toContain("原发性高血压");
      expect(wrapper.text()).toContain("苯磺酸氨氯地平片");
      expect(wrapper.text()).toContain("生化全套");
      expect(wrapper.text()).toContain("门诊病历记录");

      const sbpTab = wrapper.find('[data-testid="metric-tab-sbp"]');
      expect(sbpTab.exists()).toBe(true);
      await sbpTab.trigger("click");
      await flushPromises();

      expect((wrapper.vm as any).activeMetricCode).toBe("sbp");
    });
  });

  describe("MetricTrendChart", () => {
    it("renders SVG with polyline, points, and target range band", () => {
      const records = [
        { measuredAt: "2026-01-01", valueNum: 5.6, unit: "mmol/L" },
        { measuredAt: "2026-01-02", valueNum: 6.8, unit: "mmol/L" },
        { measuredAt: "2026-01-03", valueNum: 7.4, unit: "mmol/L" },
      ];
      const wrapper = mount(MetricTrendChart, {
        props: {
          records,
          normalMin: 3.9,
          normalMax: 6.1,
          metricName: "空腹血糖",
          unit: "mmol/L",
        },
      });

      const svg = wrapper.find("svg");
      expect(svg.exists()).toBe(true);
      // Target range band
      expect(wrapper.find(".target-band").exists()).toBe(true);
      // Polyline for trend
      expect(wrapper.find("polyline").exists()).toBe(true);
      // Data point circles
      expect(wrapper.findAll("circle").length).toBe(3);
    });

    it("safely handles 0 or 1 data point without throwing", () => {
      const wrapperEmpty = mount(MetricTrendChart, {
        props: { records: [] },
      });
      expect(wrapperEmpty.text()).toContain("暂无");

      const wrapperSingle = mount(MetricTrendChart, {
        props: {
          records: [{ measuredAt: "2026-01-01", valueNum: 6.0 }],
          normalMin: 3.9,
          normalMax: 6.1,
        },
      });
      expect(wrapperSingle.find("svg").exists()).toBe(true);
      expect(wrapperSingle.findAll("circle").length).toBe(1);
    });

    it("thins X-axis date labels to at most 10 ticks and hides dense value labels when points > 12", () => {
      const records = Array.from({ length: 35 }, (_, i) => ({
        measuredAt: `2026-01-${String(i + 1).padStart(2, "0")}`,
        valueNum: 5.0 + (i % 5) * 0.4,
        unit: "mmol/L",
      }));
      const wrapper = mount(MetricTrendChart, {
        props: {
          records,
          normalMin: 3.9,
          normalMax: 6.1,
          metricName: "空腹血糖",
          unit: "mmol/L",
        },
      });

      const dateLabels = wrapper.findAll(".trend-points text.date-label");
      expect(dateLabels.length).toBeGreaterThan(0);
      expect(dateLabels.length).toBeLessThanOrEqual(10);

      const valueLabels = wrapper.findAll(".trend-points text.value-label");
      expect(valueLabels.length).toBeLessThanOrEqual(10);
    });
  });

  describe("CopilotDrawer", () => {
    it("streams events and renders citations that trigger inspection", async () => {
      vi.spyOn(aiApi, "createAgentRun").mockResolvedValue({
        id: 88,
        status: "RUNNING",
        short_circuited: false,
      });

      vi.spyOn(aiApi, "streamAgentRun").mockImplementation(async (_runId, onFrame) => {
        onFrame({ event: "thinking", data: { thinking: "分析患者近期指标趋势..." } });
        onFrame({
          event: "tool_use",
          data: { tool: "search_knowledge", input: { query: "2型糖尿病饮食指导" } },
        });
        onFrame({
          event: "text",
          data: { text: "患者近期血糖波动，参考指南建议调整 [chunk:101] 并控制热量。" },
        });
        onFrame({
          event: "status",
          data: { status: "COMPLETED", final_output: "已生成综合干预建议" },
        });
      });

      const searchSpy = vi.spyOn(aiApi, "searchKnowledge").mockResolvedValue({
        hits: [
          {
            chunk_id: 101,
            document_id: 1,
            title: "2026 ADA 糖尿病医学诊疗标准",
            content: "生活方式干预是糖尿病管理的基础，个体化营养治疗可改善血糖控制。",
            score: 0.95,
            authority_tier: 1,
            audience_scope: "ALL",
          },
        ],
      });

      const wrapper = mount(CopilotDrawer, {
        props: {
          visible: true,
          patientId: 1,
          diseaseCode: "T2DM",
        },
      });
      await flushPromises();

      await wrapper.find('[data-testid="copilot-input"]').setValue("分析患者血糖");
      await wrapper.find('[data-testid="copilot-send-btn"]').trigger("click");
      await flushPromises();

      // Check rendered events
      expect(wrapper.text()).toContain("分析患者近期指标趋势...");
      expect(wrapper.text()).toContain("search_knowledge");
      expect(wrapper.text()).toContain("患者近期血糖波动");

      // Check chunk citation badge
      const citationBadge = wrapper.find('[data-testid="citation-chunk-101"]');
      expect(citationBadge.exists()).toBe(true);
      await citationBadge.trigger("click");
      await flushPromises();

      expect(searchSpy).toHaveBeenCalled();
      expect(wrapper.text()).toContain("2026 ADA 糖尿病医学诊疗标准");
    });

    it("aborts stream when closed or unmounted mid-stream", async () => {
      vi.spyOn(aiApi, "createAgentRun").mockResolvedValue({
        id: 99,
        status: "RUNNING",
        short_circuited: false,
      });

      let capturedSignal: AbortSignal | undefined;
      vi.spyOn(aiApi, "streamAgentRun").mockImplementation(async (_runId, _onFrame, options) => {
        capturedSignal = options?.signal;
        return new Promise(() => {
          // keep pending until aborted
        });
      });

      const wrapper = mount(CopilotDrawer, {
        props: {
          visible: true,
          patientId: 1,
          diseaseCode: "T2DM",
        },
      });
      await flushPromises();

      await wrapper.find('[data-testid="copilot-input"]').setValue("查询用药禁忌");
      await wrapper.find('[data-testid="copilot-send-btn"]').trigger("click");
      await flushPromises();

      expect(capturedSignal).toBeDefined();
      expect(capturedSignal?.aborted).toBe(false);

      // Trigger close
      await wrapper.find(".close-btn").trigger("click");
      expect(capturedSignal?.aborted).toBe(true);
    });

    it("aborts stream when unmounted mid-stream", async () => {
      vi.spyOn(aiApi, "createAgentRun").mockResolvedValue({
        id: 100,
        status: "RUNNING",
        short_circuited: false,
      });

      let capturedSignal: AbortSignal | undefined;
      vi.spyOn(aiApi, "streamAgentRun").mockImplementation(async (_runId, _onFrame, options) => {
        capturedSignal = options?.signal;
        return new Promise(() => {});
      });

      const wrapper = mount(CopilotDrawer, {
        props: {
          visible: true,
          patientId: 1,
          diseaseCode: "T2DM",
        },
      });
      await flushPromises();

      await wrapper.find('[data-testid="copilot-input"]').setValue("分析运动风险");
      await wrapper.find('[data-testid="copilot-send-btn"]').trigger("click");
      await flushPromises();

      expect(capturedSignal).toBeDefined();
      expect(capturedSignal?.aborted).toBe(false);

      wrapper.unmount();
      expect(capturedSignal?.aborted).toBe(true);
    });
  });

  describe("DoctorLayout", () => {
    it("renders navigation links, doctor name, and logout button", async () => {
      const router = createAppRouter(createMemoryHistory());
      await router.push("/doctor/queue");
      await router.isReady();

      const wrapper = mount(DoctorLayout, {
        global: {
          plugins: [router],
          stubs: {
            RouterView: {
              template: '<div id="child-view">Child Content</div>',
            },
          },
        },
      });

      expect(wrapper.text()).toContain("李医生");
      expect(wrapper.find('a[href="/doctor/queue"]').exists()).toBe(true);
      expect(wrapper.find('a[href="/doctor/knowledge"]').exists()).toBe(true);
      expect(wrapper.find('a[href="/doctor/research"]').exists()).toBe(true);
      expect(wrapper.find('a[href="/doctor/config"]').exists()).toBe(true);
      expect(wrapper.find('a[href="/doctor/data-center"]').exists()).toBe(true);
      expect(wrapper.find("#child-view").exists()).toBe(true);

      const logoutBtn = wrapper.find('[data-testid="logout-btn"]');
      expect(logoutBtn.exists()).toBe(true);
      await logoutBtn.trigger("click");
      expect(useAuthStore().isAuthenticated).toBe(false);
    });

    it("supports collapsible left sidebar, right assistant panel toggle, and nested breadcrumbs", async () => {
      window.localStorage?.clear();
      const router = createAppRouter(createMemoryHistory());
      await router.push("/doctor/patients/1");
      await router.isReady();

      const wrapper = mount(DoctorLayout, {
        global: {
          plugins: [router],
          stubs: {
            RouterView: {
              template: '<div id="child-view">Patient 360 Content</div>',
            },
          },
        },
      });

      expect(wrapper.text()).toContain("患者 360° 全景档案");
      expect(wrapper.find(".crumb-link").text()).toContain("患者队列与审核");

      const collapseBtn = wrapper.find('[data-testid="sidebar-collapse-btn"]');
      expect(collapseBtn.exists()).toBe(true);
      await collapseBtn.trigger("click");
      expect(wrapper.find(".doctor-layout").classes()).toContain("sidebar-collapsed");

      const toggleRightBtn = wrapper.find('[data-testid="toggle-right-panel"]');
      expect(toggleRightBtn.exists()).toBe(true);
      await toggleRightBtn.trigger("click");
      expect(wrapper.find(".doctor-layout").classes()).toContain("right-panel-open");
      expect(wrapper.text()).toContain("患者 360° 直达");
    });
  });
});
