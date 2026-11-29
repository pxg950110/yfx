<script setup lang="ts">
import { ref } from "vue";
import { aiApi, type KnowledgeHit, type SseFrame } from "@/api/ai";

export interface CopilotEventItem {
  id: string;
  type: "thinking" | "tool_use" | "text" | "status" | "error";
  content: string;
  tool?: string;
  input?: any;
  status?: string;
}

const props = withDefaults(
  defineProps<{
    visible: boolean;
    patientId: number | string;
    diseaseCode?: string;
    patientContext?: Record<string, any>;
  }>(),
  {
    visible: false,
    diseaseCode: "T2DM",
    patientContext: () => ({}),
  }
);

const emit = defineEmits<{
  (e: "update:visible", val: boolean): void;
  (e: "close"): void;
}>();

const query = ref("");
const isStreaming = ref(false);
const streamEvents = ref<CopilotEventItem[]>([]);
const selectedChunk = ref<KnowledgeHit | null>(null);
const chunkLoading = ref(false);
const errorMessage = ref("");

function closeDrawer() {
  emit("update:visible", false);
  emit("close");
}

async function handleSend() {
  const prompt = query.value.trim();
  if (!prompt || isStreaming.value) return;

  isStreaming.value = true;
  errorMessage.value = "";
  streamEvents.value = [];
  selectedChunk.value = null;

  try {
    const runRes = await aiApi.createAgentRun({
      role_profile: "DOCTOR_COPILOT",
      disease_code: props.diseaseCode,
      prompt,
      priority: "interactive",
      context: {
        patientId: props.patientId,
        ...props.patientContext,
      },
    });

    // If backend short-circuited or returned immediate status
    if (runRes.final_output) {
      streamEvents.value.push({
        id: "final-0",
        type: "text",
        content: runRes.final_output,
      });
      isStreaming.value = false;
      return;
    }

    // Connect to SSE stream
    await aiApi.streamAgentRun(runRes.id, (frame: SseFrame) => {
      handleFrame(frame);
    });
  } catch (err: any) {
    errorMessage.value = err.message || "Copilot 执行发生错误";
    streamEvents.value.push({
      id: "err-" + Date.now(),
      type: "error",
      content: errorMessage.value,
    });
  } finally {
    isStreaming.value = false;
  }
}

function handleFrame(frame: SseFrame) {
  const timestamp = Date.now().toString() + Math.random().toString(36).slice(2, 6);
  if (frame.event === "thinking") {
    const thinkingText = typeof frame.data === "string" ? frame.data : frame.data?.thinking || "";
    streamEvents.value.push({
      id: timestamp,
      type: "thinking",
      content: thinkingText,
    });
  } else if (frame.event === "tool_use") {
    streamEvents.value.push({
      id: timestamp,
      type: "tool_use",
      tool: frame.data?.tool || "unknown_tool",
      input: frame.data?.input,
      content: JSON.stringify(frame.data?.input || {}),
    });
  } else if (frame.event === "text") {
    const text = typeof frame.data === "string" ? frame.data : frame.data?.text || "";
    // Append to last text event if consecutive, else new text event
    const last = streamEvents.value[streamEvents.value.length - 1];
    if (last && last.type === "text") {
      last.content += text;
    } else {
      streamEvents.value.push({
        id: timestamp,
        type: "text",
        content: text,
      });
    }
  } else if (frame.event === "status") {
    streamEvents.value.push({
      id: timestamp,
      type: "status",
      status: frame.data?.status || "COMPLETED",
      content: frame.data?.final_output || `Agent 状态: ${frame.data?.status}`,
    });
  }
}

interface TextSegment {
  type: "text" | "chunk";
  content?: string;
  chunkId?: number;
}

function parseTextWithCitations(raw: string): TextSegment[] {
  const regex = /\[chunk:\s*(\d+)\]/g;
  const segments: TextSegment[] = [];
  let lastIndex = 0;
  let match: RegExpExecArray | null;

  while ((match = regex.exec(raw)) !== null) {
    if (match.index > lastIndex) {
      segments.push({
        type: "text",
        content: raw.slice(lastIndex, match.index),
      });
    }
    segments.push({
      type: "chunk",
      chunkId: parseInt(match[1], 10),
    });
    lastIndex = regex.lastIndex;
  }

  if (lastIndex < raw.length) {
    segments.push({
      type: "text",
      content: raw.slice(lastIndex),
    });
  }

  return segments;
}

async function handleInspectChunk(chunkId: number) {
  chunkLoading.value = true;
  try {
    const res = await aiApi.searchKnowledge(
      String(chunkId),
      props.diseaseCode,
      "DOCTOR",
      3
    );
    const hit = res.hits.find((h) => h.chunk_id === chunkId) || res.hits[0];
    if (hit) {
      selectedChunk.value = hit;
    } else {
      selectedChunk.value = {
        chunk_id: chunkId,
        document_id: 0,
        title: `知识分块 #${chunkId}`,
        content: "暂无更详细内容",
        score: 1.0,
        authority_tier: 1,
        audience_scope: "DOCTOR",
      };
    }
  } catch (err: any) {
    selectedChunk.value = {
      chunk_id: chunkId,
      document_id: 0,
      title: `知识分块 #${chunkId}`,
      content: `加载知识详情失败: ${err.message}`,
      score: 0,
      authority_tier: 1,
      audience_scope: "DOCTOR",
    };
  } finally {
    chunkLoading.value = false;
  }
}
</script>

<template>
  <div v-if="visible" class="copilot-drawer-overlay" @click.self="closeDrawer">
    <aside class="copilot-drawer">
      <header class="drawer-header">
        <div class="header-title-box">
          <span class="ai-sparkle">✦</span>
          <h3>AI 专病 Copilot 助手</h3>
        </div>
        <button type="button" class="close-btn" @click="closeDrawer">×</button>
      </header>

      <div class="drawer-body">
        <!-- Quick Prompts -->
        <div class="quick-prompts">
          <button
            type="button"
            class="prompt-chip"
            @click="query = '分析患者近期指标趋势与异常波动'"
          >
            指标趋势分析
          </button>
          <button
            type="button"
            class="prompt-chip"
            @click="query = '根据指南推荐个性化饮食与运动干预方案'"
          >
            干预建议生成
          </button>
        </div>

        <!-- Events Stream Container -->
        <div class="stream-container">
          <div v-if="streamEvents.length === 0 && !isStreaming" class="empty-hint">
            输入临床疑问或点击快捷指令，AI 将结合患者数据与临床指南为您提供决策支持。
          </div>

          <div
            v-for="item in streamEvents"
            :key="item.id"
            class="event-block"
            :class="'event-' + item.type"
          >
            <!-- Thinking Event -->
            <div v-if="item.type === 'thinking'" class="thinking-box">
              <span class="thinking-label">思考中:</span>
              <p class="thinking-text">{{ item.content }}</p>
            </div>

            <!-- Tool Use Event -->
            <div v-else-if="item.type === 'tool_use'" class="tool-box">
              <div class="tool-header">
                <span class="tool-tag">调用工具</span>
                <span class="tool-name">{{ item.tool }}</span>
              </div>
              <pre v-if="item.input" class="tool-input">{{ JSON.stringify(item.input, null, 2) }}</pre>
            </div>

            <!-- Text Event -->
            <div v-else-if="item.type === 'text'" class="text-box">
              <template v-for="(seg, sIdx) in parseTextWithCitations(item.content)" :key="sIdx">
                <span v-if="seg.type === 'text'">{{ seg.content }}</span>
                <button
                  v-else-if="seg.type === 'chunk' && seg.chunkId !== undefined"
                  type="button"
                  class="citation-badge"
                  :data-testid="'citation-chunk-' + seg.chunkId"
                  @click="handleInspectChunk(seg.chunkId)"
                >
                  [chunk:{{ seg.chunkId }}]
                </button>
              </template>
            </div>

            <!-- Status Event -->
            <div v-else-if="item.type === 'status'" class="status-box">
              <span class="status-tag" :class="item.status?.toLowerCase()">{{ item.status }}</span>
              <span class="status-content">{{ item.content }}</span>
            </div>

            <!-- Error Event -->
            <div v-else-if="item.type === 'error'" class="error-box">
              {{ item.content }}
            </div>
          </div>

          <!-- Citation Chunk Inspection Panel -->
          <div v-if="selectedChunk" class="chunk-inspect-card">
            <div class="chunk-inspect-header">
              <div class="chunk-title-group">
                <span class="chunk-badge">指南佐证 Tier {{ selectedChunk.authority_tier }}</span>
                <h4 class="chunk-title">{{ selectedChunk.title }}</h4>
              </div>
              <button
                type="button"
                class="chunk-close-btn"
                @click="selectedChunk = null"
              >
                ×
              </button>
            </div>
            <p class="chunk-content">{{ selectedChunk.content }}</p>
            <div class="chunk-footer">
              <span class="chunk-score">相关度: {{ (selectedChunk.score * 100).toFixed(0) }}%</span>
              <span class="chunk-id-tag">Chunk #{{ selectedChunk.chunk_id }}</span>
            </div>
          </div>
        </div>
      </div>

      <footer class="drawer-footer">
        <div class="input-row">
          <textarea
            v-model="query"
            data-testid="copilot-input"
            class="copilot-textarea"
            rows="2"
            placeholder="输入临床问题或指令 (如：结合指南分析该患者用药依从性)..."
            :disabled="isStreaming"
            @keydown.enter.prevent="handleSend"
          ></textarea>
          <button
            type="button"
            data-testid="copilot-send-btn"
            class="copilot-send-btn"
            :disabled="isStreaming || !query.trim()"
            @click="handleSend"
          >
            {{ isStreaming ? "生成中..." : "发送" }}
          </button>
        </div>
      </footer>
    </aside>
  </div>
</template>

<style scoped>
.copilot-drawer-overlay {
  position: fixed;
  inset: 0;
  background: rgba(15, 23, 42, 0.4);
  backdrop-filter: blur(2px);
  z-index: 50;
  display: flex;
  justify-content: flex-end;
}

.copilot-drawer {
  width: 480px;
  max-width: 90vw;
  height: 100vh;
  background: var(--surface);
  box-shadow: var(--shadow-lg);
  display: flex;
  flex-direction: column;
}

.drawer-header {
  height: 56px;
  border-bottom: 1px solid var(--border);
  padding: 0 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.header-title-box {
  display: flex;
  align-items: center;
  gap: 8px;
}

.ai-sparkle {
  color: var(--primary);
  font-size: 18px;
}

.drawer-header h3 {
  font-size: 15px;
  font-weight: 600;
  color: var(--text);
}

.close-btn {
  background: transparent;
  font-size: 20px;
  color: var(--text-muted);
}

.close-btn:hover {
  color: var(--text);
}

.drawer-body {
  flex: 1;
  overflow-y: auto;
  padding: 16px 20px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.quick-prompts {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.prompt-chip {
  background: var(--surface-hover);
  border: 1px solid var(--border);
  font-size: 12px;
  color: var(--text);
  padding: 4px 10px;
  border-radius: 14px;
}

.prompt-chip:hover {
  background: var(--primary-light);
  color: var(--primary);
  border-color: var(--primary);
}

.stream-container {
  display: flex;
  flex-direction: column;
  gap: 12px;
  flex: 1;
}

.empty-hint {
  color: var(--text-muted);
  font-size: 13px;
  line-height: 1.6;
  text-align: center;
  margin-top: 40px;
}

.event-block {
  border-radius: var(--radius-sm);
  font-size: 13px;
  line-height: 1.6;
}

.thinking-box {
  background: #f1f5f9;
  border-left: 3px solid #94a3b8;
  padding: 8px 12px;
  border-radius: 4px;
  color: var(--text-muted);
  font-size: 12px;
}

.thinking-label {
  font-weight: 600;
  margin-right: 4px;
}

.tool-box {
  background: #f8fafc;
  border: 1px solid var(--border);
  padding: 8px 12px;
  border-radius: 6px;
}

.tool-header {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 4px;
}

.tool-tag {
  background: #e2e8f0;
  font-size: 10px;
  font-weight: 600;
  padding: 1px 5px;
  border-radius: 3px;
  color: var(--text);
}

.tool-name {
  font-weight: 600;
  color: var(--primary);
}

.tool-input {
  font-size: 11px;
  background: #ffffff;
  padding: 6px;
  border-radius: 4px;
  overflow-x: auto;
  color: var(--text);
}

.text-box {
  background: var(--surface);
  color: var(--text);
  white-space: pre-wrap;
  word-break: break-word;
}

.citation-badge {
  display: inline-block;
  background: var(--primary-light);
  color: var(--primary);
  border: 1px solid rgba(2, 132, 199, 0.3);
  font-size: 11px;
  font-weight: 600;
  padding: 1px 6px;
  border-radius: 4px;
  margin: 0 3px;
  cursor: pointer;
  vertical-align: baseline;
}

.citation-badge:hover {
  background: var(--primary);
  color: #ffffff;
}

.status-box {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--text-muted);
}

.status-tag {
  font-size: 10px;
  padding: 2px 6px;
  border-radius: 4px;
  font-weight: 600;
}

.status-tag.completed {
  background: var(--success-light);
  color: var(--success);
}

.error-box {
  background: var(--danger-light);
  color: var(--danger);
  padding: 8px 12px;
  border-radius: 4px;
}

.chunk-inspect-card {
  background: #fffbeb;
  border: 1px solid #fde68a;
  border-radius: var(--radius-md);
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 8px;
}

.chunk-inspect-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
}

.chunk-title-group {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.chunk-badge {
  font-size: 10px;
  background: #fef3c7;
  color: #b45309;
  font-weight: 600;
  padding: 1px 6px;
  border-radius: 4px;
  width: fit-content;
}

.chunk-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
}

.chunk-close-btn {
  background: transparent;
  font-size: 16px;
  color: var(--text-muted);
}

.chunk-content {
  font-size: 12px;
  color: var(--text);
  line-height: 1.5;
}

.chunk-footer {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: var(--text-muted);
}

.drawer-footer {
  border-top: 1px solid var(--border);
  padding: 12px 20px;
  background: var(--surface);
}

.input-row {
  display: flex;
  gap: 8px;
  align-items: flex-end;
}

.copilot-textarea {
  flex: 1;
  resize: none;
  padding: 8px 10px;
  font-size: 13px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
}

.copilot-send-btn {
  background: var(--primary);
  color: #ffffff;
  padding: 8px 16px;
  font-size: 13px;
  font-weight: 500;
  border-radius: var(--radius-sm);
  height: 40px;
}

.copilot-send-btn:hover:not(:disabled) {
  background: var(--primary-hover);
}

.copilot-send-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
</style>
