/**
 * AI 知识库、智能体执行与科研辅助 API 客户端及 SSE 解析器。
 * 对应 M2/M3 ai-service `/api/ai/v1/*` 接口。
 */

import { ApiError, http, readErrorDetail } from "./http";

export interface SseFrame<T = any> {
  event: string;
  data: T;
  id?: string;
  retry?: number;
}

/**
 * 解析从 SSE 数据流中接收到的增量块文本。
 * 支持标准 SSE 格式 (event, data, id, retry, 注释行以 : 开头)。
 * 当 data 字段为有效 JSON 时自动反序列化为对象。
 */
export function parseSseChunk(raw: string): SseFrame[] {
  const blocks = raw.split(/\r?\n\r?\n/);
  const frames: SseFrame[] = [];

  for (const block of blocks) {
    const trimmed = block.trim();
    if (!trimmed) continue;

    const lines = block.split(/\r?\n/);
    let event = "message";
    let id: string | undefined;
    let retry: number | undefined;
    const dataLines: string[] = [];

    for (const line of lines) {
      if (line.startsWith(":")) {
        continue;
      }
      if (line.startsWith("event:")) {
        event = line.slice(6).trim();
      } else if (line.startsWith("data:")) {
        dataLines.push(line.slice(5).trimStart());
      } else if (line.startsWith("id:")) {
        id = line.slice(3).trim();
      } else if (line.startsWith("retry:")) {
        const parsedRetry = parseInt(line.slice(6).trim(), 10);
        if (!isNaN(parsedRetry)) retry = parsedRetry;
      }
    }

    if (dataLines.length > 0 || event !== "message") {
      const dataStr = dataLines.join("\n");
      let data: any = dataStr;
      try {
        data = JSON.parse(dataStr);
      } catch {
        // 非 JSON 保持原始字符串
      }
      frames.push({
        event,
        data,
        ...(id !== undefined ? { id } : {}),
        ...(retry !== undefined ? { retry } : {}),
      });
    }
  }

  return frames;
}

export interface KnowledgeHit {
  chunk_id: number;
  document_id: number;
  title: string;
  content: string;
  score: number;
  authority_tier: number;
  audience_scope: string;
  section_path?: string;
  [key: string]: any;
}

export interface SearchKnowledgeResponse {
  hits: KnowledgeHit[];
}

export interface KnowledgeUploadResponse {
  id: number;
  title: string;
  status: string;
  authority_tier: number;
}

export interface UrlImportRequest {
  url: string;
  disease_code: string;
  authority_tier?: number;
  audience_scope?: string;
}

export interface KnowledgeImportResponse {
  id: number;
  title: string;
  status: string;
}

export interface SubscriptionCreateRequest {
  disease_code: string;
  connector_type: "PUBMED" | "RSS" | "TRIAL";
  query_or_url: string;
  cron_expr?: string;
  max_items?: number;
}

export interface SubscriptionResponse {
  id: number;
  disease_code: string;
  connector_type: string;
}

export interface SyncJobResponse {
  job_id: number;
  fetched: number;
  ingested: number;
  status: string;
}

export interface PendingCurationItem {
  id: number;
  title: string;
  disease_code: string;
  triage_reason: string;
  authority_tier: number;
}

export interface ApproveCurationResponse {
  id: number;
  status: string;
}

export interface KnowledgeConflictItem {
  id: number;
  disease_code: string;
  new_document_id: number;
  existing_document_id: number;
  conflict_type: string;
  summary: string;
}

export interface ResolveConflictRequest {
  action: "CONFIRM_SUPERSEDE" | "DISMISS" | string;
}

export interface ResolveConflictResponse {
  id: number;
  resolution_status: string;
  action: string;
}

export interface CreateRunRequest {
  role_profile: string;
  disease_code: string;
  prompt: string;
  priority?: "interactive" | "background";
  context?: Record<string, any>;
  metrics?: Record<string, number>;
}

export interface CreateRunResponse {
  id: number;
  status: string;
  short_circuited: boolean;
  final_output?: string;
}

export interface AgentRunEvent {
  id: number;
  event_type: string;
  payload: any;
}

export interface AgentRunDetailResponse {
  id: number;
  status: string;
  role_profile: string;
  final_output: string | null;
  events: AgentRunEvent[];
}

export interface TranslateCriteriaRequest {
  query: string;
  disease_code: string;
}

export interface TranslateCriteriaResponse {
  disease_code: string;
  criteria: any;
}

export interface ResearchStatsRequest {
  rows: Record<string, any>[];
  numeric_cols: string[];
  group_col?: string;
}

export interface ExtractPreviewRequest {
  raw_text: string;
  disease_code?: string;
  patient_id?: number | null;
  patient_pseudo_id?: string | null;
  raw_event_id?: number | null;
}

export interface ExtractPreviewResponse {
  bundle: any;
  confidence: number;
  route_preview: "AUTO_COMMIT" | "FLAG_REVIEW" | string;
}

export interface CommitExtractedRequest {
  disease_code?: string;
  patient_id?: number | null;
  patient_pseudo_id?: string | null;
  raw_text?: string | null;
  bundle?: any;
  force_commit?: boolean;
  raw_event_id?: number | null;
  connector_id?: number | null;
  batch_no?: string | null;
}

export interface CommitExtractedResponse {
  route: string;
  confidence: number;
  bundle: any;
  result: any;
}

export interface ImportBatchResponse {
  batch_no: string;
  source_format: string;
  total_records: number;
  auto_committed: number;
  flagged_review: number;
  failed_records: number;
  items?: any[];
}

export const aiApi = {
  searchKnowledge(
    q: string,
    diseaseCode: string,
    callerRole: string = "DOCTOR",
    topK: number = 5
  ): Promise<SearchKnowledgeResponse> {
    return http.get<SearchKnowledgeResponse>("/api/ai/v1/knowledge/search", {
      params: {
        q,
        disease_code: diseaseCode,
        caller_role: callerRole,
        top_k: topK,
      },
    });
  },

  uploadKnowledge(formData: FormData): Promise<KnowledgeUploadResponse> {
    return http.post<KnowledgeUploadResponse>("/api/ai/v1/knowledge/upload", formData);
  },

  importKnowledgeUrl(payload: UrlImportRequest): Promise<KnowledgeImportResponse> {
    return http.post<KnowledgeImportResponse>("/api/ai/v1/knowledge/import-url", payload);
  },

  createSubscription(payload: SubscriptionCreateRequest): Promise<SubscriptionResponse> {
    return http.post<SubscriptionResponse>("/api/ai/v1/knowledge/subscriptions", payload);
  },

  triggerSync(subId: number | string): Promise<SyncJobResponse> {
    return http.post<SyncJobResponse>(`/api/ai/v1/knowledge/subscriptions/${subId}/sync`);
  },

  listPendingCuration(): Promise<PendingCurationItem[]> {
    return http.get<PendingCurationItem[]>("/api/ai/v1/knowledge/curation/pending");
  },

  approveCuration(docId: number | string): Promise<ApproveCurationResponse> {
    return http.post<ApproveCurationResponse>(
      `/api/ai/v1/knowledge/curation/${docId}/approve`
    );
  },

  listConflicts(): Promise<KnowledgeConflictItem[]> {
    return http.get<KnowledgeConflictItem[]>("/api/ai/v1/knowledge/conflicts");
  },

  resolveConflict(
    conflictId: number | string,
    action: "CONFIRM_SUPERSEDE" | "DISMISS" | string
  ): Promise<ResolveConflictResponse> {
    return http.post<ResolveConflictResponse>(
      `/api/ai/v1/knowledge/conflicts/${conflictId}/resolve`,
      { action }
    );
  },

  createAgentRun(payload: CreateRunRequest): Promise<CreateRunResponse> {
    return http.post<CreateRunResponse>("/api/ai/v1/agent/runs", payload);
  },

  getAgentRun(runId: number | string): Promise<AgentRunDetailResponse> {
    return http.get<AgentRunDetailResponse>(`/api/ai/v1/agent/runs/${runId}`);
  },

  async streamAgentRun(
    runId: number | string,
    onFrame: (frame: SseFrame) => void,
    options?: { signal?: AbortSignal }
  ): Promise<void> {
    const response = await fetch(`/api/ai/v1/agent/runs/${runId}/stream`, {
      method: "GET",
      headers: {
        Accept: "text/event-stream",
      },
      signal: options?.signal,
    });

    if (!response.ok) {
      const { errorDetail, errorData } = await readErrorDetail(response);
      throw new ApiError(response.status, response.statusText || "", errorDetail, errorData);
    }

    if (!response.body) {
      return;
    }

    const reader = response.body.getReader();
    const decoder = new TextDecoder("utf-8");
    let buffer = "";

    try {
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;

        buffer += decoder.decode(value, { stream: true });

        let boundaryIndex: number;
        while ((boundaryIndex = buffer.search(/\r?\n\r?\n/)) !== -1) {
          const match = buffer.match(/\r?\n\r?\n/);
          const delimiterLength = match ? match[0].length : 2;
          const chunk = buffer.slice(0, boundaryIndex + delimiterLength);
          buffer = buffer.slice(boundaryIndex + delimiterLength);

          const frames = parseSseChunk(chunk);
          for (const frame of frames) {
            onFrame(frame);
          }
        }
      }

      if (buffer.trim()) {
        const frames = parseSseChunk(buffer);
        for (const frame of frames) {
          onFrame(frame);
        }
      }
    } finally {
      reader.releaseLock();
    }
  },

  translateResearchCriteria(
    query: string,
    diseaseCode: string
  ): Promise<TranslateCriteriaResponse> {
    return http.post<TranslateCriteriaResponse>("/api/ai/v1/research/translate-criteria", {
      query,
      disease_code: diseaseCode,
    });
  },

  computeResearchStats(payload: ResearchStatsRequest): Promise<any> {
    return http.post<any>("/api/ai/v1/research/stats", payload);
  },

  extractPreview(payload: ExtractPreviewRequest): Promise<ExtractPreviewResponse> {
    return http.post<ExtractPreviewResponse>("/api/ai/v1/datacenter/extract-preview", payload);
  },

  commitExtracted(payload: CommitExtractedRequest): Promise<CommitExtractedResponse> {
    return http.post<CommitExtractedResponse>("/api/ai/v1/datacenter/commit-extracted", payload);
  },

  importBatch(formData: FormData): Promise<ImportBatchResponse> {
    return http.post<ImportBatchResponse>("/api/ai/v1/datacenter/import-batch", formData);
  },
};
