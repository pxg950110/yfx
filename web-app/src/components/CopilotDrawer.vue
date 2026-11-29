<script setup lang="ts">
import { ref, computed, onBeforeUnmount } from "vue";
import { aiApi, type KnowledgeHit, type SseFrame } from "@/api/ai";
import { Close, Opportunity, Position } from "@element-plus/icons-vue";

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

const drawerVisible = computed({
  get: () => props.visible,
  set: (val: boolean) => {
    emit("update:visible", val);
    if (!val) {
      closeDrawer();
    }
  },
});

const query = ref("");
const isStreaming = ref(false);
const streamEvents = ref<CopilotEventItem[]>([]);
const selectedChunk = ref<KnowledgeHit | null>(null);
const chunkLoading = ref(false);
const errorMessage = ref("");
const abortController = ref<AbortController | null>(null);

function closeDrawer() {
  if (abortController.value) {
    abortController.value.abort();
    abortController.value = null;
  }
  emit("update:visible", false);
  emit("close");
}

onBeforeUnmount(() => {
  if (abortController.value) {
    abortController.value.abort();
    abortController.value = null;
  }
});

async function handleSend() {
  const prompt = query.value.trim();
  if (!prompt || isStreaming.value) return;

  if (abortController.value) {
    abortController.value.abort();
  }
  const controller = new AbortController();
  abortController.value = controller;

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

    if (controller.signal.aborted) return;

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
    await aiApi.streamAgentRun(
      runRes.id,
      (frame: SseFrame) => {
        handleFrame(frame);
      },
      { signal: controller.signal }
    );
  } catch (err: any) {
    if (controller.signal.aborted || err.name === "AbortError") {
      return;
    }
    errorMessage.value = err.message || "Copilot 执行发生错误";
    streamEvents.value.push({
      id: "err-" + Date.now(),
      type: "error",
      content: errorMessage.value,
    });
  } finally {
    if (abortController.value === controller) {
      abortController.value = null;
    }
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
  <el-drawer
    v-model="drawerVisible"
    direction="rtl"
    size="480px"
    :with-header="false"
    :teleported="false"
    class="copilot-el-drawer"
    @close="closeDrawer"
  >
    <div class="copilot-drawer-inner">
      <header class="drawer-header">
        <div class="header-title-box">
          <el-icon class="ai-sparkle" :size="18"><Opportunity /></el-icon>
          <h3>AI 专病 Copilot 助手</h3>
        </div>
        <el-button
          type="info"
          text
          :icon="Close"
          class="close-btn"
          @click="closeDrawer"
        />
      </header>

      <div class="drawer-body">
        <!-- Quick Prompts -->
        <div class="quick-prompts">
          <el-tag
            class="prompt-chip"
            effect="plain"
            @click="query = '分析患者近期指标趋势与异常波动'"
          >
            指标趋势分析
          </el-tag>
          <el-tag
            class="prompt-chip"
            effect="plain"
            @click="query = '根据指南推荐个性化饮食与运动干预方案'"
          >
            干预建议生成
          </el-tag>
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
                <el-tag size="small" type="info" effect="plain" class="tool-tag">调用工具</el-tag>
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
              <el-tag
                size="small"
                :type="item.status?.toLowerCase() === 'completed' ? 'success' : 'info'"
                class="status-tag"
              >
                {{ item.status }}
              </el-tag>
              <span class="status-content">{{ item.content }}</span>
            </div>

            <!-- Error Event -->
            <el-alert
              v-else-if="item.type === 'error'"
              type="error"
              :title="item.content"
              :closable="false"
              show-icon
            />
          </div>

          <!-- Citation Chunk Inspection Panel -->
          <el-card
            v-if="selectedChunk"
            v-loading="chunkLoading"
            class="chunk-inspect-card"
            shadow="never"
          >
            <template #header>
              <div class="chunk-inspect-header">
                <div class="chunk-title-group">
                  <el-tag size="small" type="warning" effect="dark" class="chunk-badge">
                    指南佐证 Tier {{ selectedChunk.authority_tier }}
                  </el-tag>
                  <h4 class="chunk-title">{{ selectedChunk.title }}</h4>
                </div>
                <el-button
                  type="info"
                  text
                  :icon="Close"
                  size="small"
                  @click="selectedChunk = null"
                />
              </div>
            </template>
            <p class="chunk-content">{{ selectedChunk.content }}</p>
            <div class="chunk-footer">
              <span class="chunk-score">相关度: {{ (selectedChunk.score * 100).toFixed(0) }}%</span>
              <el-tag size="small" effect="plain">Chunk #{{ selectedChunk.chunk_id }}</el-tag>
            </div>
          </el-card>
        </div>
      </div>

      <footer class="drawer-footer">
        <div class="input-row">
          <el-input
            v-model="query"
            type="textarea"
            data-testid="copilot-input"
            class="copilot-textarea"
            :rows="2"
            placeholder="输入临床问题或指令 (Shift+Enter 换行，Enter 发送)..."
            :disabled="isStreaming"
            @keydown.enter.exact.prevent="handleSend"
          />
          <el-button
            type="primary"
            data-testid="copilot-send-btn"
            class="copilot-send-btn"
            :loading="isStreaming"
            :disabled="isStreaming || !query.trim()"
            :icon="Position"
            @click="handleSend"
          >
            {{ isStreaming ? "生成中" : "发送" }}
          </el-button>
        </div>
      </footer>
    </div>
  </el-drawer>
</template>

<style scoped>
.copilot-drawer-inner {
  height: 100%;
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
}

.drawer-header h3 {
  font-size: 15px;
  font-weight: 600;
  color: var(--text);
  margin: 0;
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
  cursor: pointer;
  border-radius: 14px;
}

.prompt-chip:hover {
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
  font-weight: 600;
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

.chunk-inspect-card {
  margin-top: 8px;
  border-color: #fde68a;
  background-color: #fffbeb;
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

.chunk-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
  margin: 0;
}

.chunk-content {
  font-size: 12px;
  color: var(--text);
  line-height: 1.5;
}

.chunk-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 8px;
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
  outline: none;
  font-family: inherit;
}

.copilot-textarea:focus {
  border-color: var(--primary);
}

.copilot-send-btn {
  height: 40px;
}
</style>
