<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, request, setTokens } from '../api/client'
import { setProfile } from '../stores/auth'

/**
 * 管理端登录页：邮箱 + 口令 + 图形验证码，一步完成
 * （验证码一次有效、2 分钟过期、不区分大小写）。
 *
 * MFA 暂不开放：后端 /admin/auth/mfa/verify 已实现，界面按当前阶段先隐藏，
 * 账号也未绑定动态口令。若后端仍返回 mfa_required，这里给出明确提示，
 * 而不是把用户卡在没有入口的第二步。后续开放时在 submit() 里补回分支。
 *
 * 与小程序端登录完全独立：没有微信授权、没有注册入口，
 * 账号由受控流程写入 admin_users，前端只负责提交凭证。
 */
const route = useRoute()
const router = useRouter()

const email = ref('')
const password = ref('')
const captcha = ref({ id: '', image: '' })
const captchaCode = ref('')
const captchaLoading = ref(false)
const error = ref('')
const submitting = ref(false)

/**
 * 左侧的手机预览：用真实小程序页面轮播，按「录入 → 匹配 → 投递 → 看板」的
 * 顺序讲故事。图片在 public/shots/ 下，接入真实产品视频时替换这一块即可。
 */
const SHOTS = [
  { file: 'app-03-today.png', label: '今天' },
  { file: 'app-04-jobs-all.png', label: '岗位库' },
  { file: 'app-15-job-detail.png', label: '岗位详情' },
  { file: 'app-16-report.png', label: '匹配报告' },
  { file: 'app-09-applications.png', label: '投递台账' },
  { file: 'app-11-tasks.png', label: '任务中心' },
  { file: 'app-10-insights.png', label: '数据看板' }
]
const shotIndex = ref(0)
let reelTimer = null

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
      error.value = '该账号已开启二次验证，当前版本暂未开放 MFA，请先在系统设置里关闭该账号的动态口令。'
      await loadCaptcha()
      submitting.value = false
      return
    }
    setTokens(data.access_token, data.refresh_token)
    setProfile(data.profile)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/overview'
    await router.replace(redirect)
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '登录失败，请重试'
    // 验证码一次有效，失败后必须换一张
    await loadCaptcha()
    submitting.value = false
  }
}

onMounted(() => {
  loadCaptcha()
  // 尊重系统的「减少动态效果」：开启时停在第一屏，不自动轮播
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
    return
  }
  reelTimer = setInterval(() => {
    shotIndex.value = (shotIndex.value + 1) % SHOTS.length
  }, 3200)
})

onBeforeUnmount(() => {
  if (reelTimer) {
    clearInterval(reelTimer)
  }
})
</script>

<template>
  <div class="login">
    <!-- 左侧：品牌海报 + 小程序实机预览 -->
    <section class="poster">
      <header class="poster-head">
        <span class="mark">OD</span>
        <span class="wordmark">OfferDesk</span>
        <span class="version">OPS · v0.1</span>
      </header>

      <div class="poster-body">
        <div class="poster-copy">
          <p class="eyebrow">运营管理后台 · OPS CONSOLE</p>
          <h1>OfferDesk</h1>
          <p class="lede">投递、简历与工单的管理侧。账号与令牌和小程序完全独立。</p>
        </div>

        <figure class="reel">
          <div class="reel-screen">
            <img
              v-for="(shot, index) in SHOTS"
              :key="shot.file"
              :src="`/shots/${shot.file}`"
              :alt="`小程序 · ${shot.label}`"
              :class="{ 'is-active': index === shotIndex }"
            />
          </div>
          <figcaption class="reel-caption">
            <i class="reel-dot"></i>小程序 · {{ SHOTS[shotIndex].label }}
          </figcaption>
        </figure>
      </div>

      <footer class="poster-foot">
        <span class="status"><i></i>本地开发环境</span>
        <span class="mono">接口 127.0.0.1:8080</span>
      </footer>
    </section>

    <!-- 右侧：登录表单 -->
    <section class="panel">
      <form class="form" @submit.prevent="submit">
        <div class="form-head">
          <h2>管理员登录</h2>
          <p>仅限受控流程创建的运营账号。</p>
        </div>

        <p v-if="error" class="alert">{{ error }}</p>

        <div class="field">
          <label for="login-email">邮箱</label>
          <input
            id="login-email"
            v-model="email"
            type="email"
            autocomplete="username"
            placeholder="ops@offerdesk.local"
          />
        </div>

        <div class="field">
          <label for="login-password">口令</label>
          <input
            id="login-password"
            v-model="password"
            type="password"
            autocomplete="current-password"
            placeholder="请输入口令"
          />
        </div>

        <div class="field">
          <label for="login-captcha">图形验证码</label>
          <div class="captcha">
            <input
              id="login-captcha"
              v-model="captchaCode"
              type="text"
              autocomplete="off"
              maxlength="4"
              placeholder="4 位字符"
            />
            <img
              v-if="captcha.image"
              :key="captcha.id"
              class="captcha-img"
              :src="captcha.image"
              alt="图形验证码"
              title="看不清？点击换一张"
              @click="loadCaptcha"
            />
            <button v-else class="captcha-refresh" type="button" :disabled="captchaLoading" @click="loadCaptcha">
              {{ captchaLoading ? '加载中…' : '获取验证码' }}
            </button>
          </div>
        </div>

        <button class="submit" type="submit" :disabled="submitting || !email || !password || !captchaCode">
          {{ submitting ? '登录中…' : '登录' }}
        </button>

        <p class="hint">
          连续输错 5 次会锁定 15 分钟。验证码不区分大小写、一次有效，看不清可点击图片换一张。
        </p>
      </form>
    </section>
  </div>
</template>

<style scoped>
.login {
  display: grid;
  grid-template-columns: minmax(0, 1.3fr) minmax(400px, 0.7fr);
  height: 100%;
  background: #0e1014;
}

/* ---------------------------------------------------------- 左侧海报 */
.poster {
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 32px;
  padding: 44px 56px 36px;
  overflow: hidden;
  color: #f4f5f1;
}

/* 极淡的网格，只做材质，不抢内容 */
.poster::before {
  content: '';
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(to right, rgba(255, 255, 255, 0.05) 1px, transparent 1px),
    linear-gradient(to bottom, rgba(255, 255, 255, 0.05) 1px, transparent 1px);
  background-size: 72px 72px;
  -webkit-mask-image: radial-gradient(120% 85% at 12% 0%, #000 20%, transparent 72%);
  mask-image: radial-gradient(120% 85% at 12% 0%, #000 20%, transparent 72%);
  pointer-events: none;
}

.poster::after {
  content: '';
  position: absolute;
  left: -160px;
  bottom: -260px;
  width: 560px;
  height: 560px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(15, 157, 88, 0.18), transparent 62%);
  pointer-events: none;
}

.poster > * {
  position: relative;
  z-index: 1;
}

.poster-head {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}

.mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 1px solid rgba(255, 255, 255, 0.28);
  border-radius: 7px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
}

.wordmark {
  color: #fff;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.version {
  margin-left: auto;
  color: rgba(255, 255, 255, 0.34);
  font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
  font-size: 11px;
  letter-spacing: 0.08em;
}

.poster-body {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  gap: 40px;
}

.poster-copy {
  max-width: 520px;
}

.eyebrow {
  margin: 0 0 18px;
  color: rgba(244, 245, 241, 0.5);
  font-size: 11px;
  letter-spacing: 0.22em;
}

.poster-copy h1 {
  margin: 0;
  font-family: 'Songti SC', 'STSong', 'SimSun', Georgia, serif;
  font-size: clamp(48px, 5.4vw, 76px);
  font-weight: 700;
  line-height: 0.96;
  letter-spacing: -0.035em;
}

.lede {
  margin: 20px 0 0;
  max-width: 30em;
  color: rgba(244, 245, 241, 0.6);
  font-size: 14px;
  line-height: 1.85;
}

/* 手机预览：实机截图轮播，像一段没有声音的产品短片 */
.reel {
  margin: 0;
  display: grid;
  justify-items: center;
  gap: 12px;
}

.reel-screen {
  position: relative;
  width: clamp(184px, 16vw, 244px);
  aspect-ratio: 9 / 19.5;
  padding: 7px;
  border: 1px solid rgba(255, 255, 255, 0.14);
  border-radius: 26px;
  background: linear-gradient(180deg, #171a1f, #0a0b0d);
  box-shadow:
    0 30px 60px -22px rgba(0, 0, 0, 0.75),
    0 0 0 1px rgba(255, 255, 255, 0.04) inset;
  overflow: hidden;
}

.reel-screen::after {
  /* 玻璃反光，让手机看起来是实体而不是截图 */
  content: '';
  position: absolute;
  inset: 7px;
  border-radius: 20px;
  background: linear-gradient(135deg, rgba(255, 255, 255, 0.1), transparent 42%);
  pointer-events: none;
}

.reel-screen img {
  position: absolute;
  inset: 7px;
  width: calc(100% - 14px);
  height: calc(100% - 14px);
  border-radius: 20px;
  object-fit: cover;
  object-position: top;
  opacity: 0;
  transition: opacity 0.9s ease;
}

.reel-screen img.is-active {
  opacity: 1;
}

.reel-caption {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  color: rgba(244, 245, 241, 0.42);
  font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
  font-size: 11px;
  letter-spacing: 0.06em;
}

.reel-dot {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: rgba(244, 245, 241, 0.4);
}

.poster-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding-top: 18px;
  border-top: 1px solid rgba(255, 255, 255, 0.08);
  color: rgba(244, 245, 241, 0.45);
  font-size: 12px;
}

.status {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.status i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--brand);
  box-shadow: 0 0 0 3px rgba(15, 157, 88, 0.18);
}

.mono {
  font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
  letter-spacing: 0.04em;
}

/* ---------------------------------------------------------- 右侧表单 */
.panel {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px 40px;
  background: var(--bg);
}

.form {
  width: 100%;
  max-width: 356px;
}

.form-head {
  margin-bottom: 28px;
}

.form-head h2 {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  letter-spacing: -0.01em;
}

.form-head p {
  margin: 6px 0 0;
  color: var(--text-muted);
  font-size: 13px;
}

.field {
  display: grid;
  gap: 7px;
  margin-bottom: 16px;
}

.field label {
  color: var(--text-muted);
  font-size: 12px;
  letter-spacing: 0.02em;
}

.field input {
  height: 44px;
  padding: 0 13px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: #fff;
  color: var(--text);
  font: inherit;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}

.field input::placeholder {
  color: #b6b9bf;
}

.field input:focus {
  outline: none;
  border-color: var(--brand);
  box-shadow: 0 0 0 3px rgba(15, 157, 88, 0.12);
}

.captcha {
  display: flex;
  gap: 10px;
}

.captcha input {
  flex: 1;
  min-width: 0;
}

.captcha-img {
  flex: 0 0 116px;
  width: 116px;
  height: 44px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: #fff;
  cursor: pointer;
  object-fit: cover;
  animation: fade-in 0.24s ease both;
  transition: opacity 0.16s ease;
}

.captcha-img:hover {
  opacity: 0.86;
}

.captcha-refresh {
  flex: 0 0 116px;
  height: 44px;
  border: 1px dashed var(--border);
  border-radius: 8px;
  background: #fff;
  color: var(--text-muted);
  font-size: 12px;
}

.submit {
  width: 100%;
  height: 46px;
  margin-top: 4px;
  border: none;
  border-radius: 8px;
  background: var(--text);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  transition: transform 0.14s ease, box-shadow 0.16s ease, opacity 0.16s ease;
}

.submit:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 8px 20px rgba(16, 18, 22, 0.18);
}

.submit:active:not(:disabled) {
  transform: translateY(0);
  box-shadow: none;
}

.submit:disabled {
  /* 未填完时不要变成一块灰砖 */
  background: rgba(22, 24, 29, 0.1);
  color: rgba(22, 24, 29, 0.4);
  cursor: not-allowed;
}

.alert {
  margin: 0 0 16px;
  padding: 10px 12px;
  border-left: 2px solid var(--danger);
  border-radius: 0 8px 8px 0;
  background: #fdecea;
  color: #a5342a;
  font-size: 12.5px;
  line-height: 1.6;
}

.hint {
  margin: 22px 0 0;
  padding-top: 16px;
  border-top: 1px solid var(--border);
  color: var(--text-muted);
  font-size: 12px;
  line-height: 1.7;
}

/* ---------------------------------------------------------- 动效 */
@keyframes rise {
  from {
    opacity: 0;
    transform: translateY(10px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}

@keyframes fade-in {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}

.poster-head,
.poster-body,
.poster-foot,
.form {
  animation: rise 0.55s cubic-bezier(0.22, 0.7, 0.24, 1) both;
}

.poster-body {
  animation-delay: 0.06s;
}

.poster-foot {
  animation-delay: 0.12s;
}

.form {
  animation-delay: 0.16s;
}

@media (prefers-reduced-motion: reduce) {
  .poster-head,
  .poster-body,
  .poster-foot,
  .form,
  .captcha-img {
    animation: none;
  }

  .reel-screen img {
    transition: none;
  }
}

/* ---------------------------------------------------------- 窄屏 */
@media (max-width: 1200px) {
  /* 窄下来之后左侧放不下手机，只留文案，避免挤成一条 */
  .reel {
    display: none;
  }
}

@media (max-width: 900px) {
  .login {
    grid-template-columns: 1fr;
    height: auto;
    min-height: 100%;
  }

  .poster {
    gap: 24px;
    padding: 36px 28px 32px;
  }

  .poster-copy h1 {
    font-size: clamp(38px, 9vw, 52px);
  }

  .poster-foot {
    display: none;
  }

  .panel {
    padding: 32px 24px 56px;
  }
}
</style>
