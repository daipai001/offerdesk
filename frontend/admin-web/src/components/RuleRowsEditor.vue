<script setup>
import { ref } from 'vue'

/**
 * 规则行级编辑器：表格 + CSV 导入/导出。
 *
 * 父组件持有行数组，这里只做行的增删、字段编辑与 CSV 解析；
 * 真正的校验（重名、长度、父族是否存在）仍由后端 RuleSnapshotCodec 统一做。
 * CSV 约定（UTF-8，首行表头可省略）：
 *   JOB_FAMILY：family,keywords,parent,enabled（keywords 用分号分隔）
 *   SKILL_ALIAS：alias,canonical,enabled
 */
const props = defineProps({
  modelValue: { type: Array, required: true },
  type: { type: String, required: true },
  /** 仅用于导出文件名，例如版本号 v14 */
  title: { type: String, default: 'draft' }
})
const emit = defineEmits(['update:modelValue', 'error'])

const fileInput = ref(null)

function blankRow() {
  return props.type === 'JOB_FAMILY'
    ? { family: '', keywords: '', parent: '', enabled: true }
    : { alias: '', canonical: '', enabled: true }
}

function addRow() {
  emit('update:modelValue', [...props.modelValue, blankRow()])
}

function removeRow(index) {
  emit('update:modelValue', props.modelValue.filter((_, i) => i !== index))
}

function csvCell(value) {
  let text = value === null || value === undefined ? '' : String(value)
  // 防 CSV 公式注入：Excel 会把 = + - @ 开头的单元格当公式执行
  if (/^[=+\-@\t\r]/.test(text)) {
    text = `'${text}`
  }
  return /[",\r\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text
}

function toCsv() {
  const header = props.type === 'JOB_FAMILY'
    ? ['family', 'keywords', 'parent', 'enabled']
    : ['alias', 'canonical', 'enabled']
  const lines = [header.join(',')]
  for (const row of props.modelValue) {
    if (props.type === 'JOB_FAMILY') {
      if (!row.family.trim()) continue
      lines.push([
        row.family.trim(),
        (row.keywords || '').trim(),
        (row.parent || '').trim(),
        row.enabled ? '1' : '0'
      ].map(csvCell).join(','))
    } else {
      if (!row.alias.trim()) continue
      lines.push([row.alias.trim(), (row.canonical || '').trim(), row.enabled ? '1' : '0']
        .map(csvCell).join(','))
    }
  }
  return lines.join('\r\n')
}

function exportCsv() {
  const blob = new Blob(['\uFEFF' + toCsv()], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `rules-${props.type}-${props.title || 'draft'}.csv`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}

/** 最小 CSV 解析：支持双引号转义、CRLF 与空行过滤，不处理多行单元格。 */
function parseCsv(text) {
  const rows = []
  let row = []
  let field = ''
  let quoted = false
  for (let i = 0; i < text.length; i += 1) {
    const ch = text[i]
    if (quoted) {
      if (ch === '"') {
        if (text[i + 1] === '"') {
          field += '"'
          i += 1
        } else {
          quoted = false
        }
      } else {
        field += ch
      }
      continue
    }
    if (ch === '"') {
      quoted = true
    } else if (ch === ',') {
      row.push(field)
      field = ''
    } else if (ch === '\n') {
      row.push(field)
      rows.push(row)
      row = []
      field = ''
    } else if (ch !== '\r') {
      field += ch
    }
  }
  if (field !== '' || row.length) {
    row.push(field)
    rows.push(row)
  }
  return rows
    .map((cells) => cells.map((cell) => {
      const trimmed = cell.trim()
      // 导出时为防公式注入加了 ' 前缀，重新导入时还原
      return trimmed.startsWith("'") && /^[=+\-@\t\r]/.test(trimmed.slice(1))
        ? trimmed.slice(1)
        : trimmed
    }))
    .filter((cells) => cells.some((cell) => cell !== ''))
}

function parseEnabled(value) {
  const text = (value || '').trim().toLowerCase()
  if (!text) return true
  if (['1', 'true', 'yes', 'y', '启用', '是'].includes(text)) return true
  if (['0', 'false', 'no', 'n', '停用', '否'].includes(text)) return false
  throw new Error(`无法识别 enabled 值：${value}（用 1/0 或 true/false）`)
}

async function onFileChange(event) {
  const file = event.target.files && event.target.files[0]
  event.target.value = ''
  if (!file) return
  try {
    const text = (await file.text()).replace(/^\uFEFF/, '')
    const rows = parseCsv(text)
    if (!rows.length) throw new Error('CSV 是空的')
    let start = 0
    const first = (rows[0][0] || '').toLowerCase()
    if (first === 'family' || first === 'alias') start = 1

    const next = []
    for (let i = start; i < rows.length; i += 1) {
      const cells = rows[i]
      if (props.type === 'JOB_FAMILY') {
        if (cells.length < 2 || cells.length > 4) {
          throw new Error(`CSV 第 ${i + 1} 行：应为 family,keywords,parent,enabled（2–4 列）`)
        }
        const [family, keywords, parent, enabled] = cells
        next.push({
          family,
          keywords: (keywords || '').replace(/[;；]/g, ';'),
          parent: parent || '',
          enabled: parseEnabled(enabled)
        })
      } else {
        if (cells.length < 2 || cells.length > 3) {
          throw new Error(`CSV 第 ${i + 1} 行：应为 alias,canonical,enabled（2–3 列）`)
        }
        const [alias, canonical, enabled] = cells
        next.push({ alias, canonical, enabled: parseEnabled(enabled) })
      }
    }
    if (!next.length) throw new Error('CSV 里没有有效规则')
    emit('error', '')
    emit('update:modelValue', next)
  } catch (err) {
    emit('error', err.message)
  }
}
</script>

<template>
  <div class="rows-editor">
    <div class="rows-tools">
      <span class="hint">
        {{ type === 'JOB_FAMILY'
          ? '关键词用分号分隔；CSV 表头 family,keywords,parent,enabled'
          : 'CSV 表头 alias,canonical,enabled' }}
      </span>
      <input ref="fileInput" type="file" accept=".csv,text/csv" class="file-input" @change="onFileChange" />
      <button class="btn btn--small" type="button" @click="fileInput.click()">导入 CSV</button>
      <button class="btn btn--small" type="button" @click="exportCsv">导出 CSV</button>
      <button class="btn btn--small btn--primary" type="button" @click="addRow">新增一行</button>
    </div>

    <table class="rows-table">
      <thead>
        <tr v-if="type === 'JOB_FAMILY'">
          <th>岗位族</th>
          <th>关键词（分号分隔）</th>
          <th>父族（可选）</th>
          <th>启用</th>
          <th></th>
        </tr>
        <tr v-else>
          <th>别名</th>
          <th>标准词</th>
          <th>启用</th>
          <th></th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="(row, index) in modelValue" :key="index">
          <template v-if="type === 'JOB_FAMILY'">
            <td><input v-model="row.family" type="text" maxlength="32" placeholder="互联网" /></td>
            <td><input v-model="row.keywords" type="text" placeholder="小程序;前端" /></td>
            <td><input v-model="row.parent" type="text" maxlength="32" placeholder="可选" /></td>
          </template>
          <template v-else>
            <td><input v-model="row.alias" type="text" maxlength="64" placeholder="JS" /></td>
            <td><input v-model="row.canonical" type="text" maxlength="64" placeholder="JavaScript" /></td>
          </template>
          <td class="center"><input v-model="row.enabled" type="checkbox" /></td>
          <td class="center">
            <button class="btn btn--small" type="button" @click="removeRow(index)">删除</button>
          </td>
        </tr>
        <tr v-if="!modelValue.length">
          <td class="empty" :colspan="type === 'JOB_FAMILY' ? 5 : 4">
            暂无规则，点「新增一行」或导入 CSV
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.rows-editor {
  display: grid;
  gap: 8px;
}

.rows-tools {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.rows-tools .hint {
  color: var(--text-muted);
  font-size: 12px;
  margin-right: auto;
}

.file-input {
  display: none;
}

.rows-table {
  width: 100%;
  border-collapse: collapse;
}

.rows-table th,
.rows-table td {
  padding: 6px 6px;
  border-bottom: 1px solid var(--border);
  text-align: left;
  font-size: 13px;
}

.rows-table th {
  color: var(--text-muted);
  font-weight: 500;
}

.rows-table input[type='text'] {
  width: 100%;
  height: 32px;
  padding: 0 8px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
  font: inherit;
}

.rows-table input[type='text']:focus {
  outline: none;
  border-color: var(--brand);
}

.rows-table .center {
  text-align: center;
}

.rows-table .empty {
  color: var(--text-muted);
  text-align: center;
}

.btn--small {
  height: 28px;
  padding: 0 10px;
  font-size: 13px;
  white-space: nowrap;
}
</style>
