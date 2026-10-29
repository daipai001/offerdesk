// 投递状态的展示映射：只负责文案和颜色。
// 状态能否推进不在这里判断，统一使用后端 /applications/{id} 返回的 allowed_transitions。
const STATUS_TEXT = {
  APPLIED: '已投',
  VIEWED: '已查看',
  ASSESSMENT: '笔试',
  TECH1: '一面',
  TECH2: '二面',
  HR: 'HR 面',
  OFFER: 'Offer',
  ACCEPTED: '已接受',
  DECLINED: '拒绝 Offer',
  REJECTED: '被拒',
  WITHDRAWN: '已放弃',
  NO_RESPONSE: '无响应',
}

// 与 status-tag 组件的 tone 对应。
const STATUS_CLASS = {
  APPLIED: 'neutral',
  VIEWED: 'blue',
  ASSESSMENT: 'orange',
  TECH1: 'blue',
  TECH2: 'blue',
  HR: 'green',
  OFFER: 'green',
  ACCEPTED: 'green',
  DECLINED: 'red',
  REJECTED: 'red',
  WITHDRAWN: 'neutral',
  NO_RESPONSE: 'orange',
}

module.exports = {
  STATUS_TEXT,
  STATUS_CLASS,
}
