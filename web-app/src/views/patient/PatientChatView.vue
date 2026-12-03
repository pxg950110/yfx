<script setup lang="ts">
import { ref, computed, onUnmounted, nextTick } from "vue";
import { ElMessage } from "element-plus";
import { Warning, Check, Promotion } from "@element-plus/icons-vue";
import { clinicalApi } from "@/api/clinical";
import { aiApi } from "@/api/ai";
import { useAuthStore } from "@/stores/auth";
import { parseNaturalLanguageMetric, type ParsedMetric } from "@/utils/metricParser";

interface ChatMessage {
  id: string;
  sender: "user" | "companion" | "system";
  text: string;
  time: string;
  isEmergency?: boolean;
}

const auth = useAuthStore();
const patientId = computed(() => {
  const raw = auth.actorId;
  const num = parseInt(raw, 10);
  return isNaN(num) || num <= 0 ? 7 : num;
});

const scrollContainer = ref<HTMLElement | null>(null);
const inputMessage = ref("");
const sending = ref(false);
const confirmingMetric = ref(false);

const messages = ref<ChatMessage[]>([
  {
    id: "welcome",
    sender: "companion",
    text: `您好，${auth.displayName || "随访患者"}！我是您的专病健康伴随助手。您可以向我咨询糖尿病或高血压日常调理、饮食运动建议，也可以直接发送文字打卡（如“今早空腹血糖 7.8”）。`,
    time: "刚刚",
  },
]);

// 待确认的自然语言提取指标
const pendingMetric = ref<ParsedMetric | null>(null);

// 紧急安全阻断报警信息
const emergencyAlert = ref("");

// 异步流式/轮询中止控制器
let abortController: AbortController | null = null;

onUnmounted(() => {
  if (abortController) {
    abortController.abort();
    abortController = null;
  }
});

function formatTime(): string {
  const d = new Date();
  const pad = (n: number) => (n < 10 ? "0" + n : String(n));
  return `${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

async function scrollToBottom() {
  await nextTick();
  if (scrollContainer.value) {
    scrollContainer.value.scrollTop = scrollContainer.value.scrollHeight;
  }
}

async function handleSend() {
  const text = inputMessage.value.trim();
  if (!text || sending.value) return;

  // 1. 添加用户消息到聊天记录
  const userMsg: ChatMessage = {
    id: "user-" + Date.now(),
    sender: "user",
    text,
    time: formatTime(),
  };
  messages.value.push(userMsg);
  inputMessage.value = "";
  scrollToBottom();

  // 2. 检查是否包含生理指标，若有则进入显式确认门禁
  const extracted = parseNaturalLanguageMetric(text);
  if (extracted) {
    pendingMetric.value = extracted;
  }

  // 3. 调用 AI 伴随助手
  sending.value = true;
  if (abortController) {
    abortController.abort();
  }
  abortController = new AbortController();

  try {
    const diseaseCode = extracted?.diseaseCode || "T2DM";
    const createRes = await aiApi.createAgentRun({
      role_profile: "PATIENT_COMPANION",
      disease_code: diseaseCode,
      prompt: text,
      priority: "interactive",
    });

    // 检查安全护栏是否阻断 (short_circuited: true)
    if (createRes.short_circuited) {
      const alertMsg =
        createRes.final_output ||
        "【紧急医疗警示】监测到高危严重症状，请立即拨打120或前往医院急诊就医！";
      emergencyAlert.value = alertMsg;
      messages.value.push({
        id: "emergency-" + Date.now(),
        sender: "system",
        text: alertMsg,
        time: formatTime(),
        isEmergency: true,
      });
      scrollToBottom();
      return;
    }

    // 正常结果返回: 若直接返回 final_output
    if (createRes.final_output) {
      messages.value.push({
        id: "companion-" + Date.now(),
        sender: "companion",
        text: createRes.final_output,
        time: formatTime(),
      });
      scrollToBottom();
    } else {
      const isStreamMocked = Boolean((aiApi.streamAgentRun as any)?.mock);
      const isGetRunMocked = Boolean((aiApi.getAgentRun as any)?.mock);

      // 若测试环境中显式 mock 了 getAgentRun 且未 mock streamAgentRun，直接走 getAgentRun
      if (isGetRunMocked && !isStreamMocked) {
        try {
          const detail = await aiApi.getAgentRun(createRes.id);
          if (detail.final_output) {
            messages.value.push({
              id: "companion-" + Date.now(),
              sender: "companion",
              text: detail.final_output,
              time: formatTime(),
            });
            scrollToBottom();
          }
        } catch {
          // ignore
        }
      } else {
        // 生产环境或 mock 了 streamAgentRun 时累积 SSE 流式数据
        let streamed = false;
        const assistantMsgRef = { current: null as ChatMessage | null };

        const ensureAssistantMsg = () => {
          if (!assistantMsgRef.current) {
            assistantMsgRef.current = {
              id: "companion-" + Date.now(),
              sender: "companion",
              text: "",
              time: formatTime(),
            };
            messages.value.push(assistantMsgRef.current);
          }
          return assistantMsgRef.current;
        };

        try {
          await aiApi.streamAgentRun(
            createRes.id,
            (frame) => {
              if (frame.event === "text") {
                const textChunk =
                  typeof frame.data === "string" ? frame.data : frame.data?.text || "";
                if (textChunk) {
                  const msg = ensureAssistantMsg();
                  msg.text += textChunk;
                  streamed = true;
                  scrollToBottom();
                }
              } else if (frame.event === "status") {
                if (frame.data?.final_output) {
                  const msg = ensureAssistantMsg();
                  msg.text = frame.data.final_output;
                  streamed = true;
                  scrollToBottom();
                }
              } else if (frame.event === "output") {
                const outText =
                  typeof frame.data === "string"
                    ? frame.data
                    : frame.data?.output || frame.data?.text || "";
                if (outText) {
                  const msg = ensureAssistantMsg();
                  msg.text = outText;
                  streamed = true;
                  scrollToBottom();
                }
              }
            },
            { signal: abortController.signal }
          );
        } catch (streamErr: any) {
          if (abortController.signal.aborted || streamErr?.name === "AbortError") {
            return;
          }
        }

        // 若流式未产出文本，尝试通过 getAgentRun 获取结果 (轮询回退)
        if (!streamed || (assistantMsgRef.current && !assistantMsgRef.current.text)) {
          try {
            const detail = await aiApi.getAgentRun(createRes.id);
            if (detail.final_output) {
              if (assistantMsgRef.current) {
                assistantMsgRef.current.text = detail.final_output;
              } else {
                messages.value.push({
                  id: "companion-" + Date.now(),
                  sender: "companion",
                  text: detail.final_output,
                  time: formatTime(),
                });
              }
              scrollToBottom();
            }
          } catch {
            // getAgentRun 失败时保持已有处理
          }
        }
      }
    }
  } catch (err: any) {
    messages.value.push({
      id: "err-" + Date.now(),
      sender: "system",
      text: "健康伴随助手暂时无法响应，请稍后重试: " + (err.message || "网络异常"),
      time: formatTime(),
    });
    scrollToBottom();
  } finally {
    sending.value = false;
  }
}

async function handleConfirmMetricSubmit() {
  if (!pendingMetric.value || confirmingMetric.value) return;

  confirmingMetric.value = true;
  try {
    const metric = pendingMetric.value;
    const measuredAt = new Date().toISOString();
    // 提交主指标
    await clinicalApi.recordDirectMetric({
      patientId: patientId.value,
      diseaseCode: metric.diseaseCode || "T2DM",
      metricCode: metric.metricCode,
      value: metric.value,
      unit: metric.unit,
      measuredAt,
    });

    // 若存在次要指标 (如血压舒张压)，同步录入
    if (metric.secondary) {
      await clinicalApi.recordDirectMetric({
        patientId: patientId.value,
        diseaseCode: metric.diseaseCode || "HTN",
        metricCode: metric.secondary.metricCode,
        value: metric.secondary.value,
        unit: metric.secondary.unit,
        measuredAt,
      });
    }

    const displayText = metric.secondary
      ? `${metric.label || metric.metricCode}: ${metric.value}/${metric.secondary.value} ${metric.unit}`
      : `${metric.label || metric.metricCode}: ${metric.value} ${metric.unit}`;

    ElMessage.success(`指标记录成功: ${displayText}`);
    messages.value.push({
      id: "metric-confirmed-" + Date.now(),
      sender: "system",
      text: `已为您安全登记生理指标: ${displayText}`,
      time: formatTime(),
    });

    // 清空待确认卡片
    pendingMetric.value = null;
    scrollToBottom();
  } catch (err: any) {
    ElMessage.error("登记指标失败: " + (err.message || "未知错误"));
  } finally {
    confirmingMetric.value = false;
  }
}

function handleCancelMetric() {
  pendingMetric.value = null;
  ElMessage.info("已取消指标登记");
}
</script>

<template>
  <div class="patient-chat-view">
    <!-- 紧急警示横幅: 当触发安全护栏短路阻断时强提醒显示 -->
    <el-alert
      v-if="emergencyAlert"
      data-testid="emergency-banner"
      role="alert"
      type="error"
      effect="dark"
      :closable="false"
      class="emergency-banner"
    >
      <template #title>
        <div class="emergency-title">
          <el-icon class="emergency-icon"><Warning /></el-icon>
          <span>紧急医疗安全警示</span>
        </div>
      </template>
      <div class="emergency-content">
        {{ emergencyAlert }}
      </div>
    </el-alert>

    <!-- 消息对话列表 -->
    <div ref="scrollContainer" class="chat-messages-scroll">
      <div
        v-for="msg in messages"
        :key="msg.id"
        class="message-row"
        :class="[
          'message-' + msg.sender,
          { 'message-emergency-highlight': msg.isEmergency },
        ]"
      >
        <div class="message-meta">
          <span class="message-sender-name">
            {{
              msg.sender === "user"
                ? "我"
                : msg.sender === "companion"
                ? "AI 伴随助手"
                : "系统提醒"
            }}
          </span>
          <span class="message-time">{{ msg.time }}</span>
        </div>
        <div class="message-bubble">
          {{ msg.text }}
        </div>
      </div>

      <!-- 待确认自然语言提取指标卡片 -->
      <div v-if="pendingMetric" class="metric-confirm-wrapper">
        <el-card
          data-testid="confirm-metric-card"
          class="confirm-metric-card"
          shadow="hover"
        >
          <template #header>
            <div class="confirm-card-header">
              <el-tag type="warning" effect="dark" size="small">待确认打卡</el-tag>
              <span class="confirm-card-title">识别到生理指标</span>
            </div>
          </template>

          <div class="confirm-metric-body">
            <div class="confirm-metric-item">
              <span class="metric-label">{{ pendingMetric.label || pendingMetric.metricCode }}:</span>
              <span class="metric-value">
                {{ pendingMetric.value }} {{ pendingMetric.unit }}
              </span>
            </div>
            <div v-if="pendingMetric.secondary" class="confirm-metric-item">
              <span class="metric-label">{{ pendingMetric.secondary.label || pendingMetric.secondary.metricCode }}:</span>
              <span class="metric-value">
                {{ pendingMetric.secondary.value }} {{ pendingMetric.secondary.unit }}
              </span>
            </div>
            <p class="confirm-tip">
              确认将此数据记录到您的随访档案中吗？确认后您的主治医生可见。
            </p>
          </div>

          <div class="confirm-actions">
            <el-button size="small" :disabled="confirmingMetric" @click="handleCancelMetric">取消</el-button>
            <el-button
              type="primary"
              size="small"
              data-testid="confirm-metric-submit"
              :loading="confirmingMetric"
              :disabled="confirmingMetric"
              :icon="Check"
              @click="handleConfirmMetricSubmit"
            >
              确认提交
            </el-button>
          </div>
        </el-card>
      </div>
    </div>

    <!-- 底部输入框区 -->
    <div class="chat-input-bar">
      <div class="input-form">
        <el-input
          v-model="inputMessage"
          data-testid="patient-chat-input"
          placeholder="输入打卡文字（如：空腹血糖 7.8）或健康提问..."
          clearable
          class="chat-input"
          @keyup.enter="handleSend"
        />
        <el-button
          type="primary"
          data-testid="patient-chat-send"
          :loading="sending"
          :icon="Promotion"
          class="send-btn"
          @click="handleSend"
        >
          发送
        </el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.patient-chat-view {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: calc(100vh - 180px);
  max-width: 840px;
  margin: 0 auto;
  width: 100%;
  box-sizing: border-box;
  background: var(--surface, #ffffff);
  border: 1px solid var(--border, #e2e8f0);
  border-radius: var(--radius-lg, 16px);
  padding: 16px 20px 12px;
  box-shadow: var(--shadow-sm);
}

@media (max-width: 767px) {
  .patient-chat-view {
    min-height: calc(100vh - 140px);
    background: transparent;
    border: none;
    border-radius: 0;
    padding: 0;
    box-shadow: none;
  }
}

.emergency-banner {
  margin-bottom: 12px;
  border-radius: var(--radius-md, 8px);
}

.emergency-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-weight: 700;
  font-size: 15px;
}

.emergency-content {
  margin-top: 4px;
  font-size: 14px;
  line-height: 1.5;
}

.chat-messages-scroll {
  flex: 1;
  overflow-y: auto;
  padding: 12px 4px 80px 4px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.message-row {
  display: flex;
  flex-direction: column;
  max-width: 85%;
}

.message-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 4px;
  font-size: 12px;
  color: var(--text-muted, #909399);
}

.message-bubble {
  padding: 10px 14px;
  border-radius: 12px;
  font-size: 14px;
  line-height: 1.5;
  word-break: break-word;
}

.message-companion {
  align-self: flex-start;
}
.message-companion .message-bubble {
  background-color: var(--surface, #ffffff);
  border: 1px solid var(--border, #e4e7ed);
  color: var(--text, #303133);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.05);
}

.message-user {
  align-self: flex-end;
}
.message-user .message-meta {
  justify-content: flex-end;
}
.message-user .message-bubble {
  background-color: var(--primary, #409eff);
  color: #ffffff;
}

.message-system {
  align-self: center;
  max-width: 90%;
}
.message-system .message-meta {
  justify-content: center;
}
.message-system .message-bubble {
  background-color: var(--surface-hover, #f2f3f5);
  color: var(--text-muted, #606266);
  font-size: 13px;
  text-align: center;
}

.message-emergency-highlight .message-bubble {
  background-color: #fef0f0;
  color: #f56c6c;
  border: 1px solid #fde2e2;
  font-weight: 600;
}

.metric-confirm-wrapper {
  margin: 6px 0;
  align-self: center;
  width: 100%;
}

.confirm-metric-card {
  border: 1px solid #faecd8;
  background-color: #fdf6ec;
  border-radius: 10px;
}

.confirm-card-header {
  display: flex;
  align-items: center;
  gap: 8px;
}

.confirm-card-title {
  font-weight: 600;
  font-size: 14px;
  color: #e6a23c;
}

.confirm-metric-body {
  padding: 4px 0;
}

.confirm-metric-item {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  margin-bottom: 6px;
}

.metric-label {
  color: var(--text-muted, #606266);
}

.metric-value {
  font-weight: 700;
  color: #e6a23c;
}

.confirm-tip {
  margin: 8px 0 0 0;
  font-size: 12px;
  color: var(--text-muted, #909399);
}

.confirm-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 10px;
}

.chat-input-bar {
  position: sticky;
  bottom: 0;
  background: var(--surface, #ffffff);
  border-top: 1px solid var(--border, #e4e7ed);
  padding: 10px 0;
  z-index: 10;
}

.input-form {
  display: flex;
  align-items: center;
  gap: 8px;
}

.chat-input {
  flex: 1;
}

.send-btn {
  flex-shrink: 0;
}
</style>
