import { describe, it, expect, vi, beforeEach } from "vitest";
import { mount, flushPromises } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory } from "vue-router";
import { createAppRouter } from "@/router";
import DataCenterView from "@/views/doctor/DataCenterView.vue";
import { clinicalApi } from "@/api/clinical";
import { aiApi } from "@/api/ai";
import { useAuthStore } from "@/stores/auth";

describe("DataCenterView & AI Data Center Suite", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    useAuthStore().loginAsDoctor("DOC-1", "李医生");
    vi.restoreAllMocks();
  });

  it("Tab 1 (Overview & Quality): renders summary KPI cards, missing domain breakdown, and quality table with navigation", async () => {
    const overviewSpy = vi.spyOn(clinicalApi, "getDataCenterOverview").mockResolvedValue({
      totalPatients: 150,
      totalEncounters: 420,
      totalDiagnoses: 680,
      totalMedications: 950,
      totalReports: 1200,
      totalDocuments: 310,
      averageQualityScore: 86.5,
      missingDomainCounts: {
        ENCOUNTER: 12,
        MEDICATION: 8,
        LAB_REPORT: 5,
      },
    });

    const qualitySpy = vi.spyOn(clinicalApi, "listDataQuality").mockResolvedValue([
      {
        patientId: 1,
        patientPseudoId: "PSEUDO-001",
        score: 92.0,
        baselineScore: 90.0,
        encounterScore: 95.0,
        diagnosisScore: 100.0,
        medicationScore: 85.0,
        reportScore: 90.0,
        metricScore: 92.0,
        missingDomains: [],
        evaluatedAt: "2026-01-10T12:00:00Z",
      },
      {
        patientId: 2,
        patientPseudoId: "PSEUDO-002",
        score: 58.5,
        baselineScore: 80.0,
        encounterScore: 50.0,
        diagnosisScore: 60.0,
        medicationScore: 40.0,
        reportScore: 50.0,
        metricScore: 70.0,
        missingDomains: ["ENCOUNTER", "MEDICATION"],
        evaluatedAt: "2026-01-10T12:00:00Z",
      },
    ]);

    vi.spyOn(clinicalApi, "listConnectors").mockResolvedValue([]);
    vi.spyOn(clinicalApi, "listBatches").mockResolvedValue([]);

    const router = createAppRouter(createMemoryHistory());
    await router.push("/doctor/data-center");
    await router.isReady();

    const wrapper = mount(DataCenterView, {
      global: {
        plugins: [router],
      },
    });
    await flushPromises();

    expect(overviewSpy).toHaveBeenCalled();
    expect(qualitySpy).toHaveBeenCalled();

    // Check KPI cards
    expect(wrapper.find('[data-testid="kpi-patients"]').text()).toContain("150");
    expect(wrapper.find('[data-testid="kpi-encounters"]').text()).toContain("420");
    expect(wrapper.find('[data-testid="kpi-diagnoses"]').text()).toContain("680");
    expect(wrapper.find('[data-testid="kpi-medications"]').text()).toContain("950");
    expect(wrapper.find('[data-testid="kpi-reports"]').text()).toContain("1200");
    expect(wrapper.find('[data-testid="kpi-documents"]').text()).toContain("310");
    expect(wrapper.find('[data-testid="kpi-quality-score"]').text()).toContain("86.5");

    // Missing domain summary tags
    const missingSummary = wrapper.find('[data-testid="missing-domains-summary"]');
    expect(missingSummary.exists()).toBe(true);
    expect(missingSummary.text()).toContain("ENCOUNTER");
    expect(missingSummary.text()).toContain("12");

    // Quality table
    const table = wrapper.find('[data-testid="quality-table"]');
    expect(table.exists()).toBe(true);
    expect(table.text()).toContain("PSEUDO-001");
    expect(table.text()).toContain("PSEUDO-002");
    expect(table.text()).toContain("92");
    expect(table.text()).toContain("58.5");

    // Navigate to patient 360
    const viewBtn = wrapper.find('[data-testid="view-patient-1"]');
    expect(viewBtn.exists()).toBe(true);
  });

  it("Tab 2 (Connectors & Batch Import): tests connector, toggles switch, triggers sync, creates connector, and imports multimodal file", async () => {
    vi.spyOn(clinicalApi, "getDataCenterOverview").mockResolvedValue({
      totalPatients: 0,
      totalEncounters: 0,
      totalDiagnoses: 0,
      totalMedications: 0,
      totalReports: 0,
      totalDocuments: 0,
      averageQualityScore: 0,
      missingDomainCounts: {},
    });
    vi.spyOn(clinicalApi, "listDataQuality").mockResolvedValue([]);

    const connectorsSpy = vi.spyOn(clinicalApi, "listConnectors").mockResolvedValue([
      {
        id: 10,
        name: "HIS门诊视图连接器",
        sourceType: "HIS_DB_VIEW",
        endpointOrPath: "jdbc:postgresql://localhost:5432/his_db",
        configJson: "{}",
        cronExpr: "0 0 * * * ?",
        watermarkColumn: "updated_at",
        watermarkValue: "2026-01-01 00:00:00",
        enabled: true,
        status: "ACTIVE",
        lastSyncAt: "2026-01-10T08:00:00Z",
        totalIngested: 1250,
        createdAt: "2026-01-01T00:00:00Z",
      },
      {
        id: 12,
        name: "错误状态连接器",
        sourceType: "LIS_API",
        endpointOrPath: "https://lis.hospital.org/api/v1/results",
        configJson: "{}",
        cronExpr: "0 0 * * * ?",
        watermarkColumn: "updated_at",
        watermarkValue: null,
        enabled: false,
        status: "ERROR",
        lastSyncAt: "2026-01-10T07:00:00Z",
        totalIngested: 5,
        createdAt: "2026-01-01T00:00:00Z",
      },
      {
        id: 13,
        name: "运行中连接器",
        sourceType: "FHIR_R4",
        endpointOrPath: "https://fhir.hospital.org/r4",
        configJson: "{}",
        cronExpr: "0 0 * * * ?",
        watermarkColumn: "updated_at",
        watermarkValue: null,
        enabled: true,
        status: "RUNNING",
        lastSyncAt: null,
        totalIngested: 0,
        createdAt: "2026-01-01T00:00:00Z",
      },
      {
        id: 14,
        name: "空闲连接器",
        sourceType: "HIS_DB_VIEW",
        endpointOrPath: "jdbc:postgresql://localhost:5432/his_view",
        configJson: "{}",
        cronExpr: "0 0 * * * ?",
        watermarkColumn: "updated_at",
        watermarkValue: null,
        enabled: true,
        status: "IDLE",
        lastSyncAt: null,
        totalIngested: 0,
        createdAt: "2026-01-01T00:00:00Z",
      },
    ]);

    const batchesSpy = vi.spyOn(clinicalApi, "listBatches").mockResolvedValue([
      {
        id: 1,
        connectorId: 10,
        batchNo: "BATCH-20260110-001",
        sourceFormat: "HIS_DB_VIEW",
        totalRecords: 50,
        autoCommitted: 45,
        flaggedReview: 4,
        failedRecords: 1,
        qualityScore: 88.0,
        status: "COMPLETED",
        errorMessage: null,
        createdAt: "2026-01-10T08:00:00Z",
        finishedAt: "2026-01-10T08:05:00Z",
      },
    ]);

    const testSpy = vi.spyOn(clinicalApi, "testConnector").mockResolvedValue({ status: "UP", latencyMs: 24 });
    const toggleSpy = vi.spyOn(clinicalApi, "toggleConnector").mockResolvedValue({
      id: 10,
      name: "HIS门诊视图连接器",
      sourceType: "HIS_DB_VIEW",
      endpointOrPath: "jdbc:postgresql://localhost:5432/his_db",
      configJson: "{}",
      cronExpr: "0 0 * * * ?",
      watermarkColumn: "updated_at",
      watermarkValue: "2026-01-01 00:00:00",
      enabled: false,
      status: "INACTIVE",
      lastSyncAt: "2026-01-10T08:00:00Z",
      totalIngested: 1250,
      createdAt: "2026-01-01T00:00:00Z",
    });

    const syncSpy = vi.spyOn(clinicalApi, "syncConnector").mockResolvedValue({
      id: 2,
      connectorId: 10,
      batchNo: "BATCH-20260110-002",
      sourceFormat: "HIS_DB_VIEW",
      totalRecords: 10,
      autoCommitted: 10,
      flaggedReview: 0,
      failedRecords: 0,
      qualityScore: 95.0,
      status: "COMPLETED",
      errorMessage: null,
      createdAt: "2026-01-10T09:00:00Z",
      finishedAt: "2026-01-10T09:01:00Z",
    });

    const createSpy = vi.spyOn(clinicalApi, "createConnector").mockResolvedValue({
      id: 11,
      name: "LIS检验API连接器",
      sourceType: "LIS_API",
      endpointOrPath: "https://lis.hospital.org/api/v1/results",
      configJson: "{}",
      cronExpr: "0 */30 * * * ?",
      watermarkColumn: "result_time",
      watermarkValue: null,
      enabled: true,
      status: "ACTIVE",
      lastSyncAt: null,
      totalIngested: 0,
      createdAt: "2026-01-10T10:00:00Z",
    });

    const importSpy = vi.spyOn(aiApi, "importBatch").mockResolvedValue({
      batch_no: "BATCH-IMPORT-001",
      source_format: "CSV",
      total_records: 20,
      auto_committed: 18,
      flagged_review: 2,
      failed_records: 0,
      items: [],
    });

    const router = createAppRouter(createMemoryHistory());
    await router.push("/doctor/data-center");
    await router.isReady();

    const wrapper = mount(DataCenterView, {
      global: { plugins: [router] },
    });
    await flushPromises();

    // Switch to tab 2 (Connectors & Batch Import)
    const tabs = wrapper.findAll(".el-tabs__item");
    if (tabs.length > 1) {
      await tabs[1].trigger("click");
      await flushPromises();
    }

    // Verify connectors table rendered
    expect(connectorsSpy).toHaveBeenCalled();
    expect(batchesSpy).toHaveBeenCalled();
    expect(wrapper.text()).toContain("HIS门诊视图连接器");

    // Connector status tag semantic colors: ACTIVE->success, ERROR->danger, RUNNING->warning, IDLE->info
    const statusTags = wrapper
      .findAll('[data-testid="connectors-table"] .el-tag')
      .filter((t) => ["ACTIVE", "ERROR", "RUNNING", "IDLE"].includes(t.text().trim()));
    expect(statusTags.length).toBe(4);
    const tagType = (el: ReturnType<typeof wrapper.find>) =>
      (el.element as HTMLElement).className;
    expect(tagType(statusTags.find((t) => t.text().trim() === "ACTIVE")!)).toContain("el-tag--success");
    expect(tagType(statusTags.find((t) => t.text().trim() === "ERROR")!)).toContain("el-tag--danger");
    expect(tagType(statusTags.find((t) => t.text().trim() === "RUNNING")!)).toContain("el-tag--warning");
    expect(tagType(statusTags.find((t) => t.text().trim() === "IDLE")!)).toContain("el-tag--info");

    // Test connector
    const testBtn = wrapper.find('[data-testid="test-connector-10"]');
    expect(testBtn.exists()).toBe(true);
    await testBtn.trigger("click");
    await flushPromises();
    expect(testSpy).toHaveBeenCalledWith(10);

    // Toggle switch
    const toggleBtn = wrapper.find('[data-testid="toggle-connector-10"]');
    expect(toggleBtn.exists()).toBe(true);
    await toggleBtn.trigger("click");
    await flushPromises();
    expect(toggleSpy).toHaveBeenCalledWith(10);

    // Trigger sync
    const syncBtn = wrapper.find('[data-testid="sync-connector-10"]');
    expect(syncBtn.exists()).toBe(true);
    await syncBtn.trigger("click");
    await flushPromises();
    expect(syncSpy).toHaveBeenCalledWith(10);

    // Create connector dialog flow
    const openCreateBtn = wrapper.find('[data-testid="btn-create-connector"]');
    expect(openCreateBtn.exists()).toBe(true);

    // Dirty the form first to prove reopening resets all fields
    (wrapper.vm as any).connectorForm.name = "残留旧值连接器";
    (wrapper.vm as any).connectorForm.sourceType = "FHIR_R4";
    (wrapper.vm as any).connectorForm.endpointOrPath = "https://stale.example.com/old";
    (wrapper.vm as any).connectorForm.cronExpr = "9 9 9 9 9 ?";
    (wrapper.vm as any).connectorForm.watermarkColumn = "stale_col";
    (wrapper.vm as any).connectorForm.watermarkValue = "2020-01-01 00:00:00";
    (wrapper.vm as any).connectorForm.configJson = "{\"stale\": true}";
    (wrapper.vm as any).connectorForm.enabled = false;

    await openCreateBtn.trigger("click");
    await flushPromises();

    // All connectorForm fields must be reset to defaults when the dialog opens
    const formAfterOpen = (wrapper.vm as any).connectorForm;
    expect(formAfterOpen.name).toBe("");
    expect(formAfterOpen.sourceType).toBe("HIS_DB_VIEW");
    expect(formAfterOpen.endpointOrPath).toBe("");
    expect(formAfterOpen.configJson).toBe("{}");
    expect(formAfterOpen.cronExpr).toBe("0 0 * * * ?");
    expect(formAfterOpen.watermarkColumn).toBe("updated_at");
    expect(formAfterOpen.watermarkValue).toBe("");
    expect(formAfterOpen.enabled).toBe(true);

    (wrapper.vm as any).connectorForm.name = "LIS检验API连接器";
    (wrapper.vm as any).connectorForm.sourceType = "LIS_API";
    (wrapper.vm as any).connectorForm.endpointOrPath = "https://lis.hospital.org/api/v1/results";
    (wrapper.vm as any).connectorForm.cronExpr = "0 */30 * * * ?";
    await (wrapper.vm as any).handleCreateConnector();
    await flushPromises();
    expect(createSpy).toHaveBeenCalledWith(expect.objectContaining({
      name: "LIS检验API连接器",
      sourceType: "LIS_API",
      endpointOrPath: "https://lis.hospital.org/api/v1/results",
    }));

    // After successful creation the form must be reset again
    const formAfterCreate = (wrapper.vm as any).connectorForm;
    expect(formAfterCreate.name).toBe("");
    expect(formAfterCreate.sourceType).toBe("HIS_DB_VIEW");
    expect(formAfterCreate.endpointOrPath).toBe("");
    expect(formAfterCreate.enabled).toBe(true);

    // Multimodal batch import
    (wrapper.vm as any).uploadDiseaseCode = "T2DM";
    const testFile = new File(["col1,col2\nval1,val2"], "sample.csv", { type: "text/csv" });
    (wrapper.vm as any).uploadFile = testFile;
    await (wrapper.vm as any).handleImportBatch();
    await flushPromises();
    expect(importSpy).toHaveBeenCalled();
    expect(wrapper.find('[data-testid="import-result"]').text()).toContain("BATCH-IMPORT-001");
    expect(wrapper.find('[data-testid="import-result"]').text()).toContain("18");
  });

  it("Tab 3 (AI Governance Workbench): previews extraction, shows confidence/route preview, and triggers commit", async () => {
    vi.spyOn(clinicalApi, "getDataCenterOverview").mockResolvedValue({
      totalPatients: 0,
      totalEncounters: 0,
      totalDiagnoses: 0,
      totalMedications: 0,
      totalReports: 0,
      totalDocuments: 0,
      averageQualityScore: 0,
      missingDomainCounts: {},
    });
    vi.spyOn(clinicalApi, "listDataQuality").mockResolvedValue([]);
    vi.spyOn(clinicalApi, "listConnectors").mockResolvedValue([]);
    vi.spyOn(clinicalApi, "listBatches").mockResolvedValue([]);

    const extractSpy = vi.spyOn(aiApi, "extractPreview").mockResolvedValue({
      bundle: {
        encounter: {
          encounter_type: "OUTPATIENT",
          chief_complaint: "口干多饮伴消瘦1月余",
          department: "内分泌科",
          attending_doctor: "王主任",
          visit_at: "2026-01-05 09:30:00",
        },
        diagnoses: [
          { icd10_code: "E11.9", disease_name: "2型糖尿病", diagnosis_type: "MAIN" },
        ],
        medications: [
          { drug_name: "格华止", generic_name: "二甲双胍片", dosage: "0.5g", frequency: "TID", route: "口服" },
        ],
        lab_reports: [
          { report_name: "生化全套", abnormal_flag: true, items: [{ item_name: "空腹血糖", item_value: 9.8, unit: "mmol/L" }] },
        ],
        metrics: [
          { metric_code: "fasting_glucose", value_num: 9.8, unit: "mmol/L" },
        ],
        clinical_documents: [
          { doc_type: "OUTPATIENT_RECORD", title: "内分泌科门诊病历" },
        ],
      },
      confidence: 0.94,
      route_preview: "AUTO_COMMIT",
    });

    const commitSpy = vi.spyOn(aiApi, "commitExtracted").mockResolvedValue({
      route: "AUTO_COMMITTED",
      confidence: 0.94,
      bundle: {},
      result: { patientId: 1, status: "COMMITTED" },
    });

    const router = createAppRouter(createMemoryHistory());
    await router.push("/doctor/data-center");
    await router.isReady();

    const wrapper = mount(DataCenterView, {
      global: { plugins: [router] },
    });
    await flushPromises();

    // Switch to tab 3 (AI Governance)
    const tabs = wrapper.findAll(".el-tabs__item");
    if (tabs.length > 2) {
      await tabs[2].trigger("click");
      await flushPromises();
    }

    // Load sample text
    const loadSampleBtn = wrapper.find('[data-testid="btn-load-sample"]');
    expect(loadSampleBtn.exists()).toBe(true);
    await loadSampleBtn.trigger("click");
    expect((wrapper.vm as any).rawText).toContain("主诉");

    // Click AI Extract Preview
    const previewBtn = wrapper.find('[data-testid="btn-extract-preview"]');
    expect(previewBtn.exists()).toBe(true);
    await previewBtn.trigger("click");
    await flushPromises();

    expect(extractSpy).toHaveBeenCalledWith(expect.objectContaining({
      disease_code: "T2DM",
    }));

    // Verify structured preview rendered
    expect(wrapper.find('[data-testid="preview-confidence"]').text()).toContain("0.94");
    expect(wrapper.find('[data-testid="preview-route"]').text()).toContain("AUTO_COMMIT");
    expect(wrapper.find('[data-testid="preview-encounter"]').text()).toContain("口干多饮伴消瘦1月余");
    expect(wrapper.find('[data-testid="preview-diagnoses"]').text()).toContain("E11.9");
    expect(wrapper.find('[data-testid="preview-medications"]').text()).toContain("二甲双胍片");
    expect(wrapper.find('[data-testid="preview-reports"]').text()).toContain("生化全套");
    expect(wrapper.find('[data-testid="preview-metrics"]').text()).toContain("9.8");

    // Auto commit
    const autoCommitBtn = wrapper.find('[data-testid="btn-auto-commit"]');
    expect(autoCommitBtn.exists()).toBe(true);
    await autoCommitBtn.trigger("click");
    await flushPromises();

    expect(commitSpy).toHaveBeenCalledWith(expect.objectContaining({
      force_commit: false,
    }));
    expect(wrapper.find('[data-testid="commit-result"]').text()).toContain("AUTO_COMMITTED");

    // Force commit
    const forceCommitBtn = wrapper.find('[data-testid="btn-force-commit"]');
    expect(forceCommitBtn.exists()).toBe(true);
    await forceCommitBtn.trigger("click");
    await flushPromises();

    expect(commitSpy).toHaveBeenCalledWith(expect.objectContaining({
      force_commit: true,
    }));
  });

  it("Tab 4 (Synthetic Data Factory): generates full synthetic clinical dataset and refreshes data", async () => {
    const overviewSpy = vi.spyOn(clinicalApi, "getDataCenterOverview").mockResolvedValue({
      totalPatients: 0,
      totalEncounters: 0,
      totalDiagnoses: 0,
      totalMedications: 0,
      totalReports: 0,
      totalDocuments: 0,
      averageQualityScore: 0,
      missingDomainCounts: {},
    });
    vi.spyOn(clinicalApi, "listDataQuality").mockResolvedValue([]);
    vi.spyOn(clinicalApi, "listConnectors").mockResolvedValue([]);
    vi.spyOn(clinicalApi, "listBatches").mockResolvedValue([]);

    const factorySpy = vi.spyOn(clinicalApi, "generateSyntheticData").mockResolvedValue({
      batchNo: "SYN-20260110-001",
      patientsCreated: 10,
      encountersCreated: 35,
      diagnosesCreated: 50,
      medicationsCreated: 70,
      reportsCreated: 90,
      documentsCreated: 35,
      metricsCreated: 150,
      averageQualityScore: 96.5,
    });

    const router = createAppRouter(createMemoryHistory());
    await router.push("/doctor/data-center");
    await router.isReady();

    const wrapper = mount(DataCenterView, {
      global: { plugins: [router] },
    });
    await flushPromises();

    // Switch to tab 4
    const tabs = wrapper.findAll(".el-tabs__item");
    if (tabs.length > 3) {
      await tabs[3].trigger("click");
      await flushPromises();
    }

    (wrapper.vm as any).factoryForm.patientCount = 10;
    (wrapper.vm as any).factoryForm.days = 90;
    (wrapper.vm as any).factoryForm.diseaseMix = "T2DM:0.5,HTN:0.5";
    (wrapper.vm as any).factoryForm.includeUnstructuredNotes = true;

    const generateBtn = wrapper.find('[data-testid="btn-generate-factory"]');
    expect(generateBtn.exists()).toBe(true);
    await generateBtn.trigger("click");
    await flushPromises();

    expect(factorySpy).toHaveBeenCalledWith({
      patientCount: 10,
      days: 90,
      diseaseMix: "T2DM:0.5,HTN:0.5",
      includeUnstructuredNotes: true,
    });

    const resultCard = wrapper.find('[data-testid="factory-result"]');
    expect(resultCard.exists()).toBe(true);
    expect(resultCard.text()).toContain("SYN-20260110-001");
    expect(resultCard.text()).toContain("10");
    expect(resultCard.text()).toContain("96.5");

    // Overview spy should be refreshed after generation
    expect(overviewSpy).toHaveBeenCalledTimes(2);
  });
});
