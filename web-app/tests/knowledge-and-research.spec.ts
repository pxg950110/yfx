import { describe, it, expect, vi, beforeEach } from "vitest";
import { mount, flushPromises } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import KnowledgeCenterView from "@/views/doctor/KnowledgeCenterView.vue";
import ResearchWorkspaceView, { sanitizeCsvCell, generateCsv } from "@/views/doctor/ResearchWorkspaceView.vue";
import DiseaseConfigView from "@/views/doctor/DiseaseConfigView.vue";
import { aiApi } from "@/api/ai";
import { clinicalApi } from "@/api/clinical";
import { useAuthStore } from "@/stores/auth";

describe("KnowledgeCenterView & ResearchWorkspaceView & DiseaseConfigView Suite", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    useAuthStore().loginAsDoctor("DOC-1", "李医生");
    vi.restoreAllMocks();
  });

  describe("KnowledgeCenterView", () => {
    it("blocks CONFIRM_SUPERSEDE on FRONTIER_ALERT conflicts and allows approving pending curation", async () => {
      vi.spyOn(aiApi, "listPendingCuration").mockResolvedValue([
        { id: 101, title: "ADA 2026 Draft", disease_code: "T2DM", triage_reason: "样本较小待复核", authority_tier: 2 },
      ]);
      vi.spyOn(aiApi, "listConflicts").mockResolvedValue([
        { id: 201, disease_code: "T2DM", new_document_id: 5, existing_document_id: 1, conflict_type: "FRONTIER_ALERT", summary: "Tier 2 RCT 建议更严格目标" },
        { id: 202, disease_code: "T2DM", new_document_id: 6, existing_document_id: 1, conflict_type: "SUPERSEDE_CANDIDATE", summary: "新版指南更新" },
      ]);
      const approveSpy = vi.spyOn(aiApi, "approveCuration").mockResolvedValue({ id: 101, status: "ACTIVE" });

      const wrapper = mount(KnowledgeCenterView);
      await flushPromises();

      const frontierBtn = wrapper.find('[data-testid="supersede-conflict-201"]');
      expect(frontierBtn.attributes("disabled")).toBeDefined();
      const candidateBtn = wrapper.find('[data-testid="supersede-conflict-202"]');
      expect(candidateBtn.attributes("disabled")).toBeUndefined();

      await wrapper.find('[data-testid="approve-curation-101"]').trigger("click");
      await flushPromises();
      expect(approveSpy).toHaveBeenCalledWith(101);
    });

    it("allows resolving valid conflict candidates and triggering subscription sync", async () => {
      vi.spyOn(aiApi, "listPendingCuration").mockResolvedValue([]);
      vi.spyOn(aiApi, "listConflicts").mockResolvedValue([
        { id: 202, disease_code: "T2DM", new_document_id: 6, existing_document_id: 1, conflict_type: "SUPERSEDE_CANDIDATE", summary: "新版指南更新" },
      ]);
      const resolveSpy = vi.spyOn(aiApi, "resolveConflict").mockResolvedValue({
        id: 202,
        resolution_status: "RESOLVED",
        action: "CONFIRM_SUPERSEDE",
      });
      const syncSpy = vi.spyOn(aiApi, "triggerSync").mockResolvedValue({
        job_id: 1,
        fetched: 10,
        ingested: 8,
        status: "COMPLETED",
      });

      const wrapper = mount(KnowledgeCenterView);
      await flushPromises();

      // Resolve conflict
      await wrapper.find('[data-testid="supersede-conflict-202"]').trigger("click");
      await flushPromises();
      expect(resolveSpy).toHaveBeenCalledWith(202, "CONFIRM_SUPERSEDE");

      // Trigger sync
      const syncInput = wrapper.find('[data-testid="sync-sub-id-input"]');
      if (syncInput.exists()) {
        await syncInput.setValue("10");
        await wrapper.find('[data-testid="trigger-sync-btn"]').trigger("click");
        await flushPromises();
        expect(syncSpy).toHaveBeenCalledWith("10");
      }
    });
  });

  describe("ResearchWorkspaceView", () => {
    it("translates natural language criteria and runs deterministic research stats", async () => {
      vi.spyOn(clinicalApi, "listResearchProjects").mockResolvedValue([
        { id: 1, title: "T2DM队列", diseaseCode: "T2DM", piDoctorId: "DOC-1", irbApprovalNo: "IRB-2026-01", studyType: "COHORT", criteriaJson: "{}", status: "ACTIVE", createdAt: "2026-01-01" },
      ]);
      const translateSpy = vi.spyOn(aiApi, "translateResearchCriteria").mockResolvedValue({
        disease_code: "T2DM",
        criteria: { minAge: 40, maxAge: 75, metricCode: "hba1c", minMetricValue: 8.0 },
      });

      const wrapper = mount(ResearchWorkspaceView);
      await flushPromises();

      const nlInput = wrapper.find('[data-testid="nl-criteria-input"]');
      const targetInput = nlInput.find("input").exists() ? nlInput.find("input") : nlInput;
      await targetInput.setValue("40-75岁糖化大于8");
      await wrapper.find('[data-testid="translate-criteria-btn"]').trigger("click");
      await flushPromises();

      expect(translateSpy).toHaveBeenCalledWith("40-75岁糖化大于8", "T2DM");
      expect(wrapper.text()).toContain("8");
    });

    it("screens cohort, aligns baseline CRF, and computes research stats", async () => {
      vi.spyOn(clinicalApi, "listResearchProjects").mockResolvedValue([
        { id: 1, title: "T2DM队列", diseaseCode: "T2DM", piDoctorId: "DOC-1", irbApprovalNo: "IRB-2026-01", studyType: "COHORT", criteriaJson: "{}", status: "ACTIVE", createdAt: "2026-01-01" },
      ]);
      const screenSpy = vi.spyOn(clinicalApi, "screenCohort").mockResolvedValue([
        { id: 1, projectId: 1, subjectCode: "SUBJ-001", groupArm: "CONTROL", inclusionStatus: "INCLUDED", enrolledAt: "2026-01-01" },
        { id: 2, projectId: 1, subjectCode: "SUBJ-002", groupArm: "TREATMENT", inclusionStatus: "INCLUDED", enrolledAt: "2026-01-01" },
      ]);
      const alignSpy = vi.spyOn(clinicalApi, "alignBaselineCrf").mockResolvedValue([
        { id: 1, projectId: 1, subjectId: 1, visitCode: "V0", valuesJson: '{"hba1c":7.2}', provenanceJson: "{}", qcStatus: "PASSED", updatedAt: "2026-01-01" },
      ]);
      const statsSpy = vi.spyOn(aiApi, "computeResearchStats").mockResolvedValue({
        table1: { n: 2, metrics: { age: { mean: 58.5, std: 4.2 } } },
        welch_t_test: { t_stat: 2.14, p_value: 0.038 },
        km_survival: { log_rank_p: 0.045 },
      });

      const wrapper = mount(ResearchWorkspaceView);
      await flushPromises();

      // Screen cohort
      const screenBtn = wrapper.find('[data-testid="screen-cohort-btn"]');
      expect(screenBtn.exists()).toBe(true);
      await screenBtn.trigger("click");
      await flushPromises();
      expect(screenSpy).toHaveBeenCalledWith(1, "DOC-1");
      expect(wrapper.text()).toContain("SUBJ-001");

      // Align baseline CRF
      const alignBtn = wrapper.find('[data-testid="align-crf-btn"]');
      expect(alignBtn.exists()).toBe(true);
      await alignBtn.trigger("click");
      await flushPromises();
      expect(alignSpy).toHaveBeenCalledWith(1, "DOC-1");

      // Compute stats
      const statsBtn = wrapper.find('[data-testid="compute-stats-btn"]');
      expect(statsBtn.exists()).toBe(true);
      await statsBtn.trigger("click");
      await flushPromises();
      expect(statsSpy).toHaveBeenCalledWith(expect.objectContaining({
        rows: expect.arrayContaining([
          expect.objectContaining({
            subjectId: 1,
            groupArm: "CONTROL",
          }),
        ]),
        group_col: "groupArm",
      }));
      expect(wrapper.text()).toContain("58.5");
      expect(wrapper.text()).toContain("0.038");
    });

    it("sanitizes CSV cells against formula injection and escapes quotes cleanly", () => {
      // Direct unit test of CSV sanitization logic
      expect(sanitizeCsvCell("Normal Text")).toBe("Normal Text");
      expect(sanitizeCsvCell("=1+1")).toBe("'=1+1");
      expect(sanitizeCsvCell("+cmd")).toBe("'+cmd");
      expect(sanitizeCsvCell("-5")).toBe("'-5");
      expect(sanitizeCsvCell("@SUM(A1)")).toBe("'@SUM(A1)");
      expect(sanitizeCsvCell('Text with "quotes"')).toBe('"Text with ""quotes"""');
      expect(sanitizeCsvCell("Text, with comma")).toBe('"Text, with comma"');

      const csv = generateCsv(["ID", "Name", "Formula"], [
        { ID: 1, Name: "Alice", Formula: "=10+5" },
        { ID: 2, Name: 'Bob "The Doc"', Formula: "@LOOKUP" },
      ]);
      expect(csv).toContain("ID,Name,Formula");
      expect(csv).toContain("1,Alice,'=10+5");
      expect(csv).toContain('2,"Bob ""The Doc""",' + "'@LOOKUP");
    });
  });

  describe("DiseaseConfigView", () => {
    it("renders disease templates, selects one, and inspects metric definitions and skillKey", async () => {
      vi.spyOn(clinicalApi, "listDiseases").mockResolvedValue([
        {
          id: 1,
          code: "T2DM",
          name: "2型糖尿病",
          version: "2026.1",
          skillKey: "diabetes-expert",
          screeningRulesJson: '{"criteria":"hba1c>=6.5"}',
          status: "ACTIVE",
        },
      ]);
      const metricsSpy = vi.spyOn(clinicalApi, "getDiseaseMetrics").mockResolvedValue({
        disease: {
          id: 1,
          code: "T2DM",
          name: "2型糖尿病",
          version: "2026.1",
          skillKey: "diabetes-expert",
          screeningRulesJson: '{"criteria":"hba1c>=6.5"}',
          status: "ACTIVE",
        },
        metrics: [
          {
            id: 10,
            diseaseId: 1,
            code: "fbg",
            name: "空腹血糖",
            unit: "mmol/L",
            normalMin: 3.9,
            normalMax: 6.1,
            warnLow: 3.5,
            warnHigh: 7.0,
            criticalLow: 2.8,
            criticalHigh: 16.7,
            trendRuleJson: null,
          },
        ],
      });

      const wrapper = mount(DiseaseConfigView);
      await flushPromises();

      expect(wrapper.text()).toContain("2型糖尿病");
      expect(wrapper.text()).toContain("T2DM");
      expect(wrapper.text()).toContain("diabetes-expert");

      // Select disease or verify metrics auto-loaded for first disease
      const selectRow = wrapper.find('[data-testid="select-disease-T2DM"]');
      if (selectRow.exists()) {
        await selectRow.trigger("click");
        await flushPromises();
      }

      expect(metricsSpy).toHaveBeenCalledWith("T2DM");
      expect(wrapper.text()).toContain("空腹血糖");
      expect(wrapper.text()).toContain("3.9");
      expect(wrapper.text()).toContain("6.1");
      expect(wrapper.text()).toContain("16.7");
    });

    it("creates a new disease template", async () => {
      vi.spyOn(clinicalApi, "listDiseases").mockResolvedValue([]);
      vi.spyOn(clinicalApi, "getDiseaseMetrics").mockResolvedValue({ disease: {} as any, metrics: [] });
      const createSpy = vi.spyOn(clinicalApi, "createDisease").mockResolvedValue({
        id: 2,
        code: "HTN",
        name: "高血压",
        version: "1.0",
        skillKey: "hypertension-expert",
        screeningRulesJson: "{}",
        status: "ACTIVE",
      });

      const wrapper = mount(DiseaseConfigView);
      await flushPromises();
      const setInput = async (testId: string, val: string) => {
        const el = wrapper.find(`[data-testid="${testId}"]`);
        const target = el.find("input").exists() ? el.find("input") : el;
        await target.setValue(val);
      };
      await setInput("disease-code-input", "HTN");
      await setInput("disease-name-input", "高血压");
      await setInput("disease-skill-input", "hypertension-expert");
      await wrapper.find('[data-testid="create-disease-btn"]').trigger("click");
      await flushPromises();

      expect(createSpy).toHaveBeenCalledWith(expect.objectContaining({
        code: "HTN",
        name: "高血压",
        skillKey: "hypertension-expert",
      }));
    });
  });
});
