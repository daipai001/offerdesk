<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { can } from '../stores/auth'
import { chatAssistant, getAssistantStatus } from '../api/assistant'

/**
 * 管理端 AI 助手（单轮运营诊断）。
 *
 * 只解释解析失败、匹配分数和运营指标，不修改任何数据。
 * 模型上下文由后端按权限读取并脱敏；前端只提交问题、上下文类型和 ID。
 */
const CONTEXTS = [
  { value: 'OVERVIEW', label: '运营总览', hint: '近 7 天解析成功率、成本、告警与错误分布' },
  { value: 'PARSE', label: '解析诊断', hint: '输入解析任务 ID，分析失败原因与解析质量' },
  { value: 'MATCH', label: '匹配解释', hint: '输入匹配报告 ID，解释分数、封顶原因与缺口' }
]

const SUGGESTIONS = {
  OVERVIEW: [
    '最近 7 天有哪些运营异常？应该先处理什么？',
    '解析成功率偏低时，排查顺序是什么？',
    '模型成本接近预算时，有哪些降本建议？'
  ],
  PARSE: [
    '这次解析失败最可能的原因是什么？',
    '置信度低时，运营应该先检查哪些字段？',
    '什么情况下应该切换到规则模式重试？'
  ],
  MATCH: [
    '这个分数为什么被门槛封顶？',
    '覆盖率不低但分数不高，可能是什么原因？',
    '这份报告的缺口对运营调规则有什么提示？'
  ]
}

const status = ref(null)
const statusError = ref('')
const contextType = ref('OVERVIEW')
const contextId = ref('')
const question = ref('')
const messages = ref([])
const busy = ref(false)
const error = ref('')
const chatBody = ref(null)
const questionInput = ref(null)

const selectedContext = computed(() =>
  CONTEXTS.find((item) => item.value === contextType.value) || CONTEXTS[0]
)
const suggestions = computed(() => SUGGESTIONS[contextType.value] || [])
const needsContextId = computed(() => contextType.value !== 'OVERVIEW')
const canUse = computed(() => can('assistant.use'))
const unavailable = computed(() => status.value && !status.value.available)
const sendDisabled = computed(() =>
  busy.value || !canUse.value || unavailable.value || !question.value.trim()
)
const budgetText = computed(() => {
  if (!status.value) return '—'
  const spent = Number(status.value.spent_today_cny || 0)
  const budget = Number(status.value.budget_cny || 0)
  if (budget <= 0) return `¥${spent.toFixed(2)}（未设上限）`
  return `¥${spent.toFixed(2)} / ¥${budget.toFixed(2)}`
})

async function loadStatus() {
  statusError.value = ''
  try {
    status.value = await getAssistantStatus()
  } catch (requestError) {
    statusError.value = requestError.message
  }
}

function selectContext(value) {
  if (contextType.value === value) return
  contextType.value = value
  contextId.value = ''
  messages.value = []
  error.value = ''
}

function useSuggestion(text) {
  question.value = text
  nextTick(() => questionInput.value?.focus())
}

function contextLabel() {
  if (!needsContextId.value) return '运营总览'
  return `${selectedContext.value.label} #${contextId.value}`
}

async function scrollToBottom() {
  await nextTick()
  const element = chatBody.value
  if (element) {
    element.scrollTop = element.scrollHeight
  }
}

function onEnter(event) {
  if (event.isComposing) return
  event.preventDefault()
  send()
}

async function send() {
  error.value = ''
  const text = question.value.trim()
  if (!text) {
    error.value = '请输入问题'
    return
  }
  if (needsContextId.value && !/^\d+$/.test(contextId.value.trim())) {
    error.value = `请输入有效的${selectedContext.value.label} ID`
    return
  }
  if (unavailable.value) {
    error.value = 'AI 当前不可用，请先在系统设置中检查模型配置'
    return
  }

  busy.value = true
  const payload = {
    question: text,
    context_type: contextType.value,
    context_id: needsContextId.value ? Number(contextId.value.trim()) : null
  }
  messages.value.push({ role: 'user', text, context: contextLabel() })
  question.value = ''
  await scrollToBottom()
  try {
    const result = await chatAssistant(payload)
    const tokens = Number(result.tokens_in || 0) + Number(result.tokens_out || 0)
    const cost = Number(result.cost_cny || 0)
    messages.value.push({
      role: 'assistant',
      text: result.answer,
      meta: `${result.model || '模型'} · ${tokens} tokens · ¥${cost.toFixed(4)}`
    })
    loadStatus()
  } catch (requestError) {
    error.value = requestError.message
  } finally {
    busy.value = false
    await scrollToBottom()
  }
}

onMounted(loadStatus)
</script>

<template>
  <div class="assistant">
    <section class="card chat">
      <header class="chat-head">
        <div>
          <h2>AI 运营诊断助手</h2>
          <p>解释解析失败、匹配分数和近期运营异常；AI 只做解释，不参与评分，也不执行写操作。</p>
        </div>
        <span class="tag">单轮问答</span>
      </header>

      <div class="context-bar">
        <div class="context-options">
          <button
            v-for="item in CONTEXTS"
            :key="item.value"
            class="context-option"
            :class="{ 'context-option--active': contextType === item.value }"
            type="button"
            @click="selectContext(item.value)"
          >
            {{ item.label }}
          </button>
        </div>
        <input
          v-if="needsContextId"
          v-model.trim="contextId"
          class="context-id"
          type="text"
          inputmode="numeric"
          pattern="[0-9]*"
          :placeholder="`${selectedContext.label} ID`"
        />
        <span class="context-hint">{{ selectedContext.hint }}</span>
      </div>

      <div v-if="!canUse" class="inline-alert">
        当前账号缺少 <code>assistant.use</code> 权限，无法使用助手。
      </div>
      <div v-if="unavailable" class="inline-alert">
        模型未启用或缺少密钥。请到「系统设置」检查 AI 配置后再试。
      </div>
      <div v-if="error" class="inline-alert">{{ error }}</div>

      <div ref="chatBody" class="chat-body">
        <div v-if="!messages.length && !busy" class="empty-state">
          <strong>从一个运营问题开始</strong>
          <p>选择左侧的分析对象，或用下面的推荐问题快速开始。每次回答只基于当前这一轮上下文。</p>
        </div>

        <div
          v-for="(message, index) in messages"
          :key="index"
          class="message"
          :class="message.role === 'user' ? 'message--user' : 'message--assistant'"
        >
          <div class="bubble">
            <p>{{ message.text }}</p>
            <small v-if="message.role === 'user'">{{ message.context }}</small>
            <small v-else-if="message.meta">{{ message.meta }}</small>
          </div>
        </div>

        <div v-if="busy" class="message message--assistant">
          <div class="bubble bubble--typing">正在读取脱敏上下文并分析…</div>
        </div>
      </div>

      <div class="suggestions">
        <button
          v-for="item in suggestions"
          :key="item"
          class="suggestion"
          type="button"
          :disabled="busy"
          @click="useSuggestion(item)"
        >
          {{ item }}
        </button>
      </div>

      <form class="composer" @submit.prevent="send">
        <textarea
          ref="questionInput"
          v-model="question"
          class="question-input"
          maxlength="2000"
          rows="3"
          placeholder="例如：最近 7 天解析成功率偏低，应该先排查什么？"
          @keydown.enter.exact="onEnter"
        ></textarea>
        <div class="composer-foot">
          <span>{{ question.length }} / 2000</span>
          <button class="btn btn--primary send-btn" type="submit" :disabled="sendDisabled">
            发送
          </button>
        </div>
      </form>
    </section>

    <aside class="side">
      <section class="card side-card">
        <h3>运行状态</h3>
        <dl class="status-list">
          <div>
            <dt>模型</dt>
            <dd class="mono">{{ status?.model || '—' }}</dd>
          </div>
          <div>
            <dt>可用性</dt>
            <dd>
              <span class="status-dot" :class="{ 'status-dot--ok': status?.available }"></span>
              {{ status ? (status.available ? '可用' : '不可用') : '检测中' }}
            </dd>
          </div>
          <div>
            <dt>今日成本</dt>
            <dd>{{ budgetText }}</dd>
          </div>
          <div>
            <dt>限流</dt>
            <dd>{{ status?.rate_limit_per_minute ?? 10 }} 次 / 分钟</dd>
          </div>
        </dl>
        <p v-if="statusError" class="hint">状态读取失败：{{ statusError }}</p>
      </section>

      <section class="card side-card">
        <h3>安全边界</h3>
        <ul class="safety-list">
          <li>只读取聚合指标、评分元数据和截断后的脱敏摘要。</li>
          <li>不发送简历、JD 全文、用户姓名、手机号或邮箱。</li>
          <li>AI 不修改分数、不重试解析、不发布规则。</li>
          <li>每次调用都记录 token、费用和审计元数据。</li>
        </ul>
      </section>
    </aside>
  </div>
</template>

<style scoped>
.assistant {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: 16px;
  height: calc(100vh - 112px);
  min-height: 560px;
}

.chat {
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: 0;
  overflow: hidden;
}

.chat-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding: 18px 20px;
  border-bottom: 1px solid var(--border);
}

.chat-head h2 {
  margin: 0 0 4px;
  font-size: 16px;
}

.chat-head p {
  margin: 0;
  color: var(--text-muted);
  font-size: 13px;
}

.context-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  padding: 12px 20px;
  border-bottom: 1px solid var(--border);
  background: var(--surface-muted);
}

.context-options {
  display: inline-flex;
  padding: 2px;
  border-radius: 999px;
  background: var(--surface);
  border: 1px solid var(--border);
}

.context-option {
  height: 30px;
  padding: 0 12px;
  border: 0;
  border-radius: 999px;
  background: transparent;
  color: var(--text-muted);
  font-size: 13px;
}

.context-option--active {
  background: var(--text);
  color: #fff;
}

.context-id {
  width: 150px;
  height: 34px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
}

.context-id:focus {
  outline: none;
  border-color: var(--brand);
}

.context-hint {
  min-width: 200px;
  flex: 1;
  color: var(--text-muted);
  font-size: 12px;
}

.inline-alert {
  margin: 12px 20px 0;
  padding: 9px 12px;
  border-radius: var(--radius);
  background: #fdecea;
  color: var(--danger);
  font-size: 13px;
}

.inline-alert code {
  font-family: ui-monospace, "SF Mono", Menlo, Consolas, monospace;
}

.chat-body {
  flex: 1;
  min-height: 0;
  padding: 20px;
  overflow-y: auto;
  background: linear-gradient(180deg, #fbfcfc 0%, #ffffff 70%);
}

.empty-state {
  display: grid;
  place-content: center;
  height: 100%;
  min-height: 180px;
  gap: 6px;
  text-align: center;
  color: var(--text-muted);
}

.empty-state strong {
  color: var(--text);
  font-size: 15px;
}

.empty-state p {
  max-width: 420px;
  margin: 0;
  font-size: 13px;
  line-height: 20px;
}

.message {
  display: flex;
  margin-bottom: 14px;
}

.message--user {
  justify-content: flex-end;
}

.message--assistant {
  justify-content: flex-start;
}

.bubble {
  max-width: 78%;
  padding: 11px 14px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: var(--surface);
  box-shadow: var(--shadow-card);
}

.message--user .bubble {
  border-color: transparent;
  background: var(--brand);
  color: #fff;
}

.bubble p {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 13px;
  line-height: 21px;
}

.bubble small {
  display: block;
  margin-top: 7px;
  color: var(--text-muted);
  font-size: 11px;
}

.message--user .bubble small {
  color: rgba(255, 255, 255, 0.72);
}

.bubble--typing {
  color: var(--text-muted);
  font-size: 13px;
}

.suggestions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px 20px;
  border-top: 1px solid var(--border);
}

.suggestion {
  max-width: 100%;
  padding: 6px 10px;
  border: 1px solid var(--border);
  border-radius: 999px;
  background: var(--surface);
  color: var(--text-muted);
  font-size: 12px;
}

.suggestion:hover {
  border-color: var(--brand);
  color: var(--brand);
}

.composer {
  display: grid;
  gap: 8px;
  padding: 12px 20px 16px;
  border-top: 1px solid var(--border);
}

.question-input {
  width: 100%;
  min-height: 74px;
  max-height: 180px;
  padding: 10px 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
  font: inherit;
  line-height: 20px;
  resize: vertical;
}

.question-input:focus {
  outline: none;
  border-color: var(--brand);
}

.composer-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  color: var(--text-muted);
  font-size: 12px;
}

.send-btn {
  min-width: 82px;
}

.side {
  display: grid;
  gap: 16px;
  align-content: start;
  min-height: 0;
  overflow-y: auto;
}

.side-card {
  padding: 16px;
}

.side-card h3 {
  margin: 0 0 12px;
  font-size: 14px;
}

.status-list {
  display: grid;
  gap: 10px;
  margin: 0;
}

.status-list div {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
}

.status-list dt {
  color: var(--text-muted);
  font-size: 12px;
}

.status-list dd {
  margin: 0;
  text-align: right;
  font-size: 12px;
  word-break: break-all;
}

.status-dot {
  display: inline-block;
  width: 7px;
  height: 7px;
  margin-right: 4px;
  border-radius: 50%;
  background: var(--danger);
}

.status-dot--ok {
  background: var(--brand);
}

.mono {
  font-family: ui-monospace, "SF Mono", Menlo, Consolas, monospace;
}

.hint {
  margin: 10px 0 0;
  color: var(--text-muted);
  font-size: 12px;
  line-height: 18px;
}

.safety-list {
  display: grid;
  gap: 8px;
  margin: 0;
  padding-left: 18px;
  color: var(--text-muted);
  font-size: 12px;
  line-height: 18px;
}

@media (max-width: 1080px) {
  .assistant {
    grid-template-columns: minmax(0, 1fr);
    height: auto;
  }

  .chat {
    height: 72vh;
    min-height: 560px;
  }

  .side {
    grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
    overflow: visible;
  }
}
</style>
