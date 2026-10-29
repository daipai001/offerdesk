// 登录前资料缓存。
//
// 登录页在未拿到 token 时无法调用 /me，所以把上一次成功登录后的昵称、头像
// 缓存在本地，下一次打开「确认登录信息」时先回显，避免默认值覆盖后端资料。
// 头像只缓存后端返回的相对路径（/media/avatars/...），展示时再用 assetUrl 拼域名。
const PROFILE_KEY = 'offerdesk.lastProfile'
const LEGACY_NICKNAME_KEY = 'offerdesk.lastNickname'

function read() {
  const cached = wx.getStorageSync(PROFILE_KEY)
  const profile = cached && typeof cached === 'object' ? cached : {}
  return {
    nickname: profile.nickname || wx.getStorageSync(LEGACY_NICKNAME_KEY) || '',
    avatarUrl: profile.avatarUrl || '',
  }
}

function save(profile) {
  const current = read()
  const next = {
    nickname: profile && profile.nickname !== undefined
      ? String(profile.nickname || '')
      : current.nickname,
    avatarUrl: profile && profile.avatarUrl !== undefined
      ? String(profile.avatarUrl || '')
      : current.avatarUrl,
  }
  wx.setStorageSync(PROFILE_KEY, next)
  if (next.nickname) {
    wx.setStorageSync(LEGACY_NICKNAME_KEY, next.nickname)
  }
  return next
}

/** /me 系列接口返回的字段是 avatar_url（snake_case），登录接口的 user 也是。 */
function saveFromMe(me) {
  if (!me) return read()
  return save({
    nickname: me.nickname || '',
    avatarUrl: me.avatar_url || me.avatarUrl || '',
  })
}

function clear() {
  wx.removeStorageSync(PROFILE_KEY)
  wx.removeStorageSync(LEGACY_NICKNAME_KEY)
}

module.exports = {
  read,
  save,
  saveFromMe,
  clear,
}
