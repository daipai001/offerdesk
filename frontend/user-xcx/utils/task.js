// 任务展示工具：把后端 Task 统一转换成首页/任务中心共用的卡片模型。
// 任务类型文案属于展示层，后端只返回 DEADLINE / SILENT_7D 等类型值。
const TASK_TYPES = {
  DEADLINE: { icon: '截', label: '截止提醒', desc: '在截止前完成投递', tone: 'warn' },
  SILENT_7D: { icon: '静', label: '沉默提醒', desc: '投递一段时间没有回音，问一句', tone: 'due' },
  NO_RESPONSE: { icon: '催', label: '无回复', desc: '再确认一次招聘进展', tone: 'due' },
  THANKS: { icon: '谢', label: '感谢信', desc: '面试后发一封感谢信', tone: 'ready' },
  REVIEW: { icon: '评', label: '复盘', desc: '记录这次面试的得失', tone: 'ready' },
}

function pad(value) {
  return value < 10 ? `0${value}` : `${value}`
}

function localDateKey(date) {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

function formatPlanAt(value) {
  if (!value) return ''
  const matched = String(value).match(/^\d{4}-(\d{2})-(\d{2})T(\d{2}):(\d{2})/)
  if (!matched) return ''
  return `${Number(matched[1])} 月 ${Number(matched[2])} 日 ${matched[3]}:${matched[4]}`
}

function formatShortDate(dateKey) {
  const matched = String(dateKey || '').match(/^\d{4}-(\d{2})-(\d{2})/)
  if (!matched) return ''
  return `${Number(matched[1])} 月 ${Number(matched[2])} 日`
}

/**
 * 任务展示模型：due 表示今天或逾期，upcoming 表示还没到日期。
 */
function decorateTask(task) {
  const meta = TASK_TYPES[task.type] || { icon: '待', label: '跟进', desc: '需要处理的跟进任务', tone: 'ready' }
  const overdue = Number(task.overdue_days) || 0
  const planDate = String(task.plan_at || '').slice(0, 10)
  const today = localDateKey(new Date())

  let group = 'upcoming'
  let badgeText = formatShortDate(planDate)
  let badgeClass = 'neutral'
  if (overdue > 0) {
    group = 'due'
    badgeText = `逾期 ${overdue} 天`
    badgeClass = 'red'
  } else if (planDate === today) {
    group = 'due'
    badgeText = '今天'
    badgeClass = 'orange'
  }

  return {
    id: task.id,
    type: task.type || '',
    applicationId: task.application_id || '',
    jobId: task.job_id || '',
    planAt: task.plan_at || '',
    overdueDays: overdue,
    status: task.status || '',
    icon: meta.icon,
    tone: meta.tone,
    company: task.company || '岗位待办',
    label: meta.label,
    desc: meta.desc,
    planText: formatPlanAt(task.plan_at),
    badgeText,
    badgeClass,
    group,
  }
}

/**
 * 任务详情页的跳转地址：把任务上下文放在 query 里，避免详情页再查一次列表。
 */
function taskDetailUrl(task) {
  const params = [
    `id=${encodeURIComponent(task.id || '')}`,
    `type=${encodeURIComponent(task.type || '')}`,
    `company=${encodeURIComponent(task.company || '')}`,
    `application_id=${encodeURIComponent(task.applicationId || '')}`,
    `job_id=${encodeURIComponent(task.jobId || '')}`,
    `plan_at=${encodeURIComponent(task.planAt || '')}`,
    `overdue_days=${encodeURIComponent(task.overdueDays || 0)}`,
  ]
  return `/pages/task-detail/index?${params.join('&')}`
}

module.exports = {
  TASK_TYPES,
  decorateTask,
  taskDetailUrl,
  formatPlanAt,
  formatShortDate,
  localDateKey,
}
