// 职业方向漏斗埋点：失败静默忽略，不影响页面主流程。
const { request, getTokens } = require('./request')

function track(eventType, options = {}) {
  if (!getTokens() || !eventType) return
  const jobId = options.jobId === null || options.jobId === undefined || options.jobId === ''
    ? null : Number(options.jobId)
  request('/career/events', {
    method: 'POST',
    data: {
      event_type: eventType,
      direction_code: options.directionCode || null,
      job_id: Number.isFinite(jobId) ? jobId : null,
      source: options.source || 'CAREER',
    },
  }).catch(() => {})
}

module.exports = { track }
