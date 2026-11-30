import { describe, it, expect, vi } from "vitest";
import { clinicalApi } from "@/api/clinical";
import { aiApi, parseSseChunk, SseFrame } from "@/api/ai";
import { ApiError, http, readErrorDetail } from "@/api/http";

describe("Typed API clients & SSE parser", () => {
  it("parses incremental SSE frames accurately", () => {
    const raw =
      'event: thinking\ndata: {"thinking":"Analyzing HbA1c"}\n\n' +
      'event: text\ndata: {"text":"Control target < 7.0%"}\n\n' +
      'event: status\ndata: {"status":"COMPLETED","final_output":"done"}\n\n';
    const frames = parseSseChunk(raw);
    expect(frames).toHaveLength(3);
    expect(frames[0].event).toBe("thinking");
    expect(frames[0].data.thinking).toBe("Analyzing HbA1c");
    expect(frames[1].data.text).toContain("7.0%");
    expect(frames[2].data.status).toBe("COMPLETED");
  });

  it("handles SSE frames with comments, ids, retries and raw text data", () => {
    const raw =
      ": ping-comment\n\n" +
      "id: 42\nretry: 3000\nevent: custom\ndata: raw non-json text\n\n";
    const frames = parseSseChunk(raw);
    expect(frames).toHaveLength(1);
    expect(frames[0].event).toBe("custom");
    expect(frames[0].data).toBe("raw non-json text");
    expect(frames[0].id).toBe("42");
    expect(frames[0].retry).toBe(3000);
  });

  it("streams agent run frames via streamAgentRun", async () => {
    const encoder = new TextEncoder();
    const stream = new ReadableStream({
      start(controller) {
        controller.enqueue(
          encoder.encode(
            'event: step\ndata: {"step":1}\n\nevent: step\ndata: {"step":2}\n\n'
          )
        );
        controller.enqueue(
          encoder.encode(
            'event: status\ndata: {"status":"COMPLETED"}\n\n'
          )
        );
        controller.close();
      },
    });

    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      body: stream,
    });
    vi.stubGlobal("fetch", fetchMock);

    const received: SseFrame[] = [];
    await aiApi.streamAgentRun(101, (frame) => {
      received.push(frame);
    });

    expect(fetchMock).toHaveBeenCalledWith(
      "/api/ai/v1/agent/runs/101/stream",
      expect.objectContaining({
        method: "GET",
        headers: { Accept: "text/event-stream" },
      })
    );
    expect(received).toHaveLength(3);
    expect(received[0].data.step).toBe(1);
    expect(received[1].data.step).toBe(2);
    expect(received[2].event).toBe("status");
    expect(received[2].data.status).toBe("COMPLETED");

    vi.unstubAllGlobals();
  });

  it("sends actor headers on intervention listing and queries AI search", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: async () => [],
    });
    vi.stubGlobal("fetch", fetchMock);

    await clinicalApi.listInterventions(5, "PATIENT", "5", "APPROVED");
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe("/api/clinical/v1/interventions/patient/5?status=APPROVED");
    expect(init.headers["X-Actor-Role"]).toBe("PATIENT");
    expect(init.headers["X-Actor-Id"]).toBe("5");

    await aiApi.searchKnowledge("低血糖", "T2DM", "PATIENT", 3);
    const [searchUrl] = fetchMock.mock.calls[1];
    expect(searchUrl).toContain("/api/ai/v1/knowledge/search");
    expect(searchUrl).toContain("q=%E4%BD%8E%E8%A1%80%E7%B3%96");
    expect(searchUrl).toContain("disease_code=T2DM");
    expect(searchUrl).toContain("caller_role=PATIENT");
    expect(searchUrl).toContain("top_k=3");

    vi.unstubAllGlobals();
  });

  it("covers clinicalApi endpoints matching core-service contracts", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: async () => ({ success: true }),
    });
    vi.stubGlobal("fetch", fetchMock);

    await clinicalApi.listDiseases();
    expect(fetchMock.mock.calls[0][0]).toBe("/api/clinical/v1/diseases");

    await clinicalApi.createDisease({
      code: "T2DM",
      name: "2型糖尿病",
      skillKey: "t2dm_agent",
      screeningRulesJson: "{}",
    });
    expect(fetchMock.mock.calls[1][0]).toBe("/api/clinical/v1/diseases");
    expect(fetchMock.mock.calls[1][1].method).toBe("POST");

    await clinicalApi.getDiseaseMetrics("T2DM");
    expect(fetchMock.mock.calls[2][0]).toBe("/api/clinical/v1/diseases/T2DM/metrics");

    await clinicalApi.listPatients();
    expect(fetchMock.mock.calls[3][0]).toBe("/api/clinical/v1/patients");

    await clinicalApi.listCandidates();
    expect(fetchMock.mock.calls[4][0]).toBe("/api/clinical/v1/patients/candidates");

    await clinicalApi.confirmEnrollment(12, { customTargetsJson: '{"hba1c":7.0}' });
    expect(fetchMock.mock.calls[5][0]).toBe("/api/clinical/v1/patients/enrollments/12/confirm");

    await clinicalApi.listPendingReviews();
    expect(fetchMock.mock.calls[6][0]).toBe("/api/clinical/v1/enrichment/reviews");

    await clinicalApi.approveReview(33, {
      reviewerId: "DOC01",
      confirmedValue: 7.2,
      metricCode: "hba1c",
      unit: "%",
    });
    expect(fetchMock.mock.calls[7][0]).toBe("/api/clinical/v1/enrichment/reviews/33/approve");

    await clinicalApi.listPendingAlerts();
    expect(fetchMock.mock.calls[8][0]).toBe("/api/clinical/v1/alerts/pending");

    await clinicalApi.recordDirectMetric({
      patientId: 1,
      diseaseCode: "T2DM",
      metricCode: "fasting_glucose",
      value: 6.8,
      unit: "mmol/L",
    });
    expect(fetchMock.mock.calls[9][0]).toBe("/api/clinical/v1/metrics/direct");

    await clinicalApi.reviewIntervention(88, {
      doctorId: "DOC01",
      approved: true,
      contentJson: '{"text":"approved"}',
    });
    expect(fetchMock.mock.calls[10][0]).toBe("/api/clinical/v1/interventions/88/review");

    await clinicalApi.listResearchProjects();
    expect(fetchMock.mock.calls[11][0]).toBe("/api/clinical/v1/research/projects");

    await clinicalApi.createResearchProject({
      title: "T2DM Research",
      diseaseCode: "T2DM",
      piDoctorId: "DOC01",
      irbApprovalNo: "IRB-2026-001",
      studyType: "COHORT",
    });
    expect(fetchMock.mock.calls[12][0]).toBe("/api/clinical/v1/research/projects");

    await clinicalApi.screenCohort(100, "DOC01");
    expect(fetchMock.mock.calls[13][0]).toBe("/api/clinical/v1/research/projects/100/screen?actorId=DOC01");

    await clinicalApi.alignBaselineCrf(100, "DOC01");
    expect(fetchMock.mock.calls[14][0]).toBe("/api/clinical/v1/research/projects/100/crf/align-baseline?actorId=DOC01");

    await clinicalApi.exportResearchMatrix(100, "DOC01");
    expect(fetchMock.mock.calls[15][0]).toBe("/api/clinical/v1/research/projects/100/export?actorId=DOC01");

    await clinicalApi.listPatientMetrics(1);
    expect(fetchMock.mock.calls[16][0]).toBe("/api/clinical/v1/metrics/patient/1");

    await clinicalApi.listPatientEnrollments(1);
    expect(fetchMock.mock.calls[17][0]).toBe("/api/clinical/v1/patients/1/enrollments");

    await clinicalApi.getDataCenterOverview();
    expect(fetchMock.mock.calls[18][0]).toBe("/api/clinical/v1/datacenter/overview");

    await clinicalApi.listDataQuality();
    expect(fetchMock.mock.calls[19][0]).toBe("/api/clinical/v1/datacenter/quality");

    await clinicalApi.getPatientDossier(1);
    expect(fetchMock.mock.calls[20][0]).toBe("/api/clinical/v1/patients/1/dossier");

    await clinicalApi.listConnectors();
    expect(fetchMock.mock.calls[21][0]).toBe("/api/clinical/v1/datacenter/connectors");

    await clinicalApi.createConnector({
      name: "HIS-1",
      sourceType: "HIS_DB_VIEW",
      endpointOrPath: "jdbc:postgresql://localhost:5432/his",
    });
    expect(fetchMock.mock.calls[22][0]).toBe("/api/clinical/v1/datacenter/connectors");
    expect(fetchMock.mock.calls[22][1].method).toBe("POST");

    await clinicalApi.testConnector(5);
    expect(fetchMock.mock.calls[23][0]).toBe("/api/clinical/v1/datacenter/connectors/5/test");

    await clinicalApi.syncConnector(5);
    expect(fetchMock.mock.calls[24][0]).toBe("/api/clinical/v1/datacenter/connectors/5/sync");

    await clinicalApi.toggleConnector(5);
    expect(fetchMock.mock.calls[25][0]).toBe("/api/clinical/v1/datacenter/connectors/5/toggle");
    expect(fetchMock.mock.calls[25][1].method).toBe("PATCH");

    await clinicalApi.listBatches();
    expect(fetchMock.mock.calls[26][0]).toBe("/api/clinical/v1/datacenter/batches");

    await clinicalApi.generateSyntheticData({ patientCount: 5 });
    expect(fetchMock.mock.calls[27][0]).toBe("/api/clinical/v1/datacenter/synthetic-factory");

    vi.unstubAllGlobals();
  });

  it("covers aiApi endpoints matching ai-service contracts", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: async () => ({ ok: true }),
    });
    vi.stubGlobal("fetch", fetchMock);

    await aiApi.importKnowledgeUrl({
      url: "https://guidelines.org/t2dm",
      disease_code: "T2DM",
      authority_tier: 1,
    });
    expect(fetchMock.mock.calls[0][0]).toBe("/api/ai/v1/knowledge/import-url");

    await aiApi.createSubscription({
      disease_code: "T2DM",
      connector_type: "PUBMED",
      query_or_url: "diabetes clinical trials",
    });
    expect(fetchMock.mock.calls[1][0]).toBe("/api/ai/v1/knowledge/subscriptions");

    await aiApi.triggerSync(7);
    expect(fetchMock.mock.calls[2][0]).toBe("/api/ai/v1/knowledge/subscriptions/7/sync");

    await aiApi.listPendingCuration();
    expect(fetchMock.mock.calls[3][0]).toBe("/api/ai/v1/knowledge/curation/pending");

    await aiApi.approveCuration(55);
    expect(fetchMock.mock.calls[4][0]).toBe("/api/ai/v1/knowledge/curation/55/approve");

    await aiApi.listConflicts();
    expect(fetchMock.mock.calls[5][0]).toBe("/api/ai/v1/knowledge/conflicts");

    await aiApi.resolveConflict(99, "CONFIRM_SUPERSEDE");
    expect(fetchMock.mock.calls[6][0]).toBe("/api/ai/v1/knowledge/conflicts/99/resolve");
    expect(JSON.parse(fetchMock.mock.calls[6][1].body)).toEqual({ action: "CONFIRM_SUPERSEDE" });

    await aiApi.createAgentRun({
      role_profile: "DOCTOR_ASSISTANT",
      disease_code: "T2DM",
      prompt: "Review patient",
    });
    expect(fetchMock.mock.calls[7][0]).toBe("/api/ai/v1/agent/runs");

    await aiApi.getAgentRun(123);
    expect(fetchMock.mock.calls[8][0]).toBe("/api/ai/v1/agent/runs/123");

    await aiApi.translateResearchCriteria("空腹血糖大于7且年龄大于40", "T2DM");
    expect(fetchMock.mock.calls[9][0]).toBe("/api/ai/v1/research/translate-criteria");

    await aiApi.computeResearchStats({
      rows: [{ group_arm: "A", fpg: 6.5 }],
      numeric_cols: ["fpg"],
    });
    expect(fetchMock.mock.calls[10][0]).toBe("/api/ai/v1/research/stats");

    await aiApi.extractPreview({ raw_text: "糖尿病病历", disease_code: "T2DM" });
    expect(fetchMock.mock.calls[11][0]).toBe("/api/ai/v1/datacenter/extract-preview");

    await aiApi.commitExtracted({ disease_code: "T2DM", raw_text: "糖尿病病历" });
    expect(fetchMock.mock.calls[12][0]).toBe("/api/ai/v1/datacenter/commit-extracted");

    const form = new FormData();
    form.append("disease_code", "T2DM");
    await aiApi.importBatch(form);
    expect(fetchMock.mock.calls[13][0]).toBe("/api/ai/v1/datacenter/import-batch");

    vi.unstubAllGlobals();
  });

  it("throws ApiError when response is not ok", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: false,
      status: 404,
      statusText: "Not Found",
      headers: new Headers({ "content-type": "application/json" }),
      json: async () => ({ detail: "Run not found" }),
    });
    vi.stubGlobal("fetch", fetchMock);

    await expect(aiApi.getAgentRun(999)).rejects.toThrow(ApiError);
    await expect(aiApi.getAgentRun(999)).rejects.toMatchObject({
      status: 404,
      message: "Run not found",
    });
    vi.unstubAllGlobals();
  });

  it("handles non-json error responses gracefully", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: false,
      status: 502,
      statusText: "Bad Gateway",
      text: async () => "Proxy error occurred",
    });
    vi.stubGlobal("fetch", fetchMock);

    await expect(http.get("/some/error/endpoint")).rejects.toThrow(ApiError);
    await expect(http.get("/some/error/endpoint")).rejects.toMatchObject({
      status: 502,
      message: "Proxy error occurred",
    });
    vi.unstubAllGlobals();
  });

  it("handles HTML 502 error responses safely where response.json throws SyntaxError and text is read once", async () => {
    let textReadCount = 0;
    let jsonReadCount = 0;
    const fetchMock = vi.fn().mockResolvedValue({
      ok: false,
      status: 502,
      statusText: "Bad Gateway",
      text: async () => {
        textReadCount++;
        return "<html><body>502 Bad Gateway from Nginx</body></html>";
      },
      json: async () => {
        jsonReadCount++;
        throw new SyntaxError("Unexpected token < in JSON at position 0");
      },
    });
    vi.stubGlobal("fetch", fetchMock);

    await expect(http.get("/api/bad-gateway")).rejects.toThrow(ApiError);
    await expect(http.get("/api/bad-gateway")).rejects.toMatchObject({
      status: 502,
      message: "<html><body>502 Bad Gateway from Nginx</body></html>",
    });
    expect(textReadCount).toBe(2); // once per attempt in the two expect calls
    expect(jsonReadCount).toBe(0); // must not attempt response.json() and consume stream
    vi.unstubAllGlobals();
  });

  it("does not set Content-Type header when uploading FormData", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: async () => ({ id: 1, title: "Test Doc", status: "ACTIVE" }),
    });
    vi.stubGlobal("fetch", fetchMock);

    const formData = new FormData();
    formData.append("disease_code", "T2DM");
    await aiApi.uploadKnowledge(formData);

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe("/api/ai/v1/knowledge/upload");
    expect(init.method).toBe("POST");
    expect(init.headers["Content-Type"]).toBeUndefined();
    expect(init.body).toBe(formData);
    vi.unstubAllGlobals();
  });

  it("extracts structured and raw error details via readErrorDetail", async () => {
    const jsonRes = new Response(JSON.stringify({ detail: "Invalid metric value" }), {
      status: 422,
      statusText: "Unprocessable Entity",
    });
    const parsedJson = await readErrorDetail(jsonRes);
    expect(parsedJson.errorDetail).toBe("Invalid metric value");
    expect(parsedJson.errorData).toEqual({ detail: "Invalid metric value" });

    const textRes = new Response("Raw upstream gateway timeout", {
      status: 504,
      statusText: "Gateway Timeout",
    });
    const parsedText = await readErrorDetail(textRes);
    expect(parsedText.errorDetail).toBe("Raw upstream gateway timeout");
    expect(parsedText.errorData).toBeNull();
  });
});
