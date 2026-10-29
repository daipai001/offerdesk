<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, request, setTokens } from '../api/client'
import { setProfile } from '../stores/auth'

/**
 * 管理端登录页。
 *
 * 第一步：邮箱 + 口令 + 图形验证码（验证码一次有效，2 分钟过期）；
 * 若该账号在后台开启了 MFA，后端会返回 mfa_required 与 mfa_ticket，
 * 页面再切到第二步输入 6 位动态码换正式令牌。MFA 当前未在界面开放绑定入口，
 * 属于预留能力，后端接口已按文档实现。
 *
 * 与小程序端登录完全独立：没有微信授权、没有注册入口，
 * 账号由受控流程写入 admin_users，前端只负责提交凭证。
 */
const route = useRoute()
const router = useRouter()

const stage = ref('password')
const email = ref('')
const password = ref('')
const code = ref('')
const mfaTicket = ref('')
const captcha = ref({ id: '', image: '' })
const captchaCode = ref('')
const captchaLoading = ref(false)
const error = ref('')
const submitting = ref(false)

async function loadCaptcha() {
  captchaLoading.value = true
  try {
    const data = await request('/admin/auth/captcha')
    captcha.value = { id: data.captcha_id, image: data.image }
    captchaCode.value = ''
  } catch (err) {
    error.value = '图形验证码加载失败，请点击图片重试'
  } finally {
    captchaLoading.value = false
  }
}

async function submit() {
  if (submitting.value) {
    return
  }
  error.value = ''
  submitting.value = true
  try {
    if (stage.value === 'password') {
      const data = await request('/admin/auth/login', {
        method: 'POST',
        body: {
          email: email.value.trim(),
          password: password.value,
          captcha_id: captcha.value.id,
          captcha_code: captchaCode.value.trim()
        }
      })
      if (data.mfa_required) {
        mfaTicket.value = data.mfa_ticket || ''
        stage.value = 'mfa'
        submitting.value = false
        return
      }
      await finish(data)
      return
    }
    const data = await request('/admin/auth/mfa/verify', {
      method: 'POST',
      body: { mfa_ticket: mfaTicket.value, code: code.value.trim() }
    })
    await finish(data)
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '登录失败，请重试'
    if (stage.value === 'mfa') {
      code.value = ''
      // 票据过期或账号被锁：退回第一步重新登录
      if (error.value.includes('超时') || error.value.includes('锁定')) {
        backToPassword()
      }
    } else {
      // 验证码一次有效，失败后必须换一张
      await loadCaptcha()
    }
    submitting.value = false
  }
}

async function finish(data) {
  setTokens(data.access_token, data.refresh_token)
  setProfile(data.profile)
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/overview'
  await router.replace(redirect)
}

function backToPassword() {
  stage.value = 'password'
  code.value = ''
  mfaTicket.value = ''
  submitting.value = false
}

onMounted(loadCaptcha)
</script>

<template>
  <div class="login">
    <form class="login-card" @submit.prevent="submit">
      <header>
        <span class="mark">OD</span>
        <h1>OfferDesk 运营管理后台</h1>
        <p v-if="stage === 'password'">管理端与小程序是两套账号体系，请使用管理员账号登录。</p>
        <p v-else>口令已通过，请输入 Authenticator App 中的 6 位动态码（每 30 秒刷新）。</p>
      </header>

      <div v-if="error" class="alert">{{ error }}</div>

      <template v-if="stage === 'password'">
        <div class="field">
          <label for="email">邮箱</label>
          <input id="email" v-model="email" type="email" autocomplete="username" placeholder="ops@offerdesk.local" />
        </div>

        <div class="field">
          <label for="password">口令</label>
          <input id="password" v-model="password" type="password" autocomplete="current-password" placeholder="请输入口令" />
        </div>

        <div class="field">
          <label for="captcha">图形验证码</label>
          <div class="captcha-row">
            <input
              id="captcha"
              v-model="captchaCode"
              type="text"
              autocomplete="off"
              maxlength="4"
              placeholder="4 位字符"
            />
            <img
              v-if="captcha.image"
              class="captcha-img"
              :src="captcha.image"
              alt="图形验证码"
              title="看不清？点击换一张"
              @click="loadCaptcha"
            />
            <button v-else class="btn btn--small" type="button" :disabled="captchaLoading" @click="loadCaptcha">
              {{ captchaLoading ? '加载中…' : '刷新' }}
            </button>
          </div>
        </div>

        <button
          class="btn btn--primary btn--block"
          type="submit"
          :disabled="submitting || !email || !password || !captchaCode"
        >
          {{ submitting ? '登录中…' : '登录' }}
        </button>
      </template>

      <template v-else>
        <div class="account">{{ email }}</div>

        <div class="field">
          <label for="code">6 位动态码</label>
          <input
            id="code"
            v-model="code"
            class="code"
            type="text"
            inputmode="numeric"
            autocomplete="one-time-code"
            maxlength="6"
            placeholder="000000"
          />
        </div>

        <button class="btn btn--primary btn--block" type="submit" :disabled="submitting || code.length !== 6">
          {{ submitting ? '验证中…' : '验证并登录' }}
        </button>
        <button class="btn btn--block link" type="button" @click="backToPassword">返回上一步</button>
      </template>

      <footer>
        连续输错 5 次会锁定 15 分钟。验证码不区分大小写、一次有效，看不清可点击图片换一张。
      </footer>
    </form>
  </div>
</template>

<style scoped>
.login {
  display: grid;
  place-items: center;
  height: 100%;
  background: var(--sidebar);
}

.login-card {
  width: 380px;
  padding: 32px;
  background: var(--surface);
  border-radius: var(--radius-card);
  box-shadow: 0 12px 32px rgba(0, 0, 0, 0.24);
}

header {
  margin-bottom: 24px;
}

.mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  margin-bottom: 12px;
  border-radius: var(--radius);
  background: var(--brand);
  color: #fff;
  font-weight: 600;
}

header h1 {
  margin: 0 0 8px;
  font-size: 18px;
}

header p {
  margin: 0;
  color: var(--text-muted);
  font-size: 13px;
  line-height: 20px;
}

.account {
  margin-bottom: 16px;
  padding: 8px 12px;
  border-radius: var(--radius);
  background: var(--brand-soft);
  color: var(--brand);
  font-size: 13px;
}

.captcha-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.captcha-row input {
  flex: 1;
}

.captcha-img {
  width: 120px;
  height: 40px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  cursor: pointer;
  background: #fff;
}

.code {
  font-family: var(--mono, monospace);
  font-size: 20px;
  letter-spacing: 8px;
  text-align: center;
}

.link {
  margin-top: 8px;
  background: transparent;
  border: none;
  color: var(--text-muted);
}

footer {
  margin-top: 16px;
  color: var(--text-muted);
  font-size: 12px;
  line-height: 18px;
}
</style>
