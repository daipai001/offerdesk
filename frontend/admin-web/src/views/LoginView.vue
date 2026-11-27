<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, request, setTokens } from '../api/client'
import { setProfile } from '../stores/auth'

/**
 * 管理端登录页：邮箱 + 口令 + 图形验证码；已绑定 MFA 的账号进入第二步动态码校验。
 * （验证码一次有效、2 分钟过期、不区分大小写）
 *
 * 与小程序端登录完全独立：没有微信授权、没有注册入口，
 * 账号由受控流程写入 admin_users，前端只负责提交凭证。
 */
const route = useRoute()
const router = useRouter()

const apiBase = import.meta.env.VITE_API_BASE_URL
  || (import.meta.env.DEV ? 'http://127.0.0.1:8080' : window.location.origin)
const apiHost = apiBase.replace(/^https?:\/\//, '').replace(/\/+$/, '')
const environmentLabel = import.meta.env.DEV ? '本地开发环境' : '生产环境'

const email = ref('')
const password = ref('')
const captcha = ref({ id: '', image: '' })
const captchaCode = ref('')
const captchaLoading = ref(false)
const error = ref('')
const submitting = ref(false)
const mfaStep = ref(false)
const mfaTicket = ref('')
const mfaCode = ref('')

/**
 * 左侧文案轮播：按运营后台四条核心链路循环高亮，配合标题流光与伪终端脉搏行，
 * 不放小程序手机框，保持纯管理端调性。
 */
const SCENES = [
  {
    code: '01 / PARSE',
    tag: '解析任务队列',
    headline: '规则兜底，模型择优，解析全程可观测',
    detail: '监控 JD 与简历解析耗时、自动重试与降级比率，异常工单一键定位。',
    trace: 'WATCH  analyzer.mode=AUTO  ·  fallback=RULE  ·  retry_window=10m'
  },
  {
    code: '02 / MATCH',
    tag: '匹配质量与规则',
    headline: 'AI 只负责读懂，打分与门槛始终由规则裁决',
    detail: '草稿行级编辑、CSV 导入导出与版本快照，每次规则发布都有完整基线。',
    trace: 'GUARD  score_engine=DETERMINISTIC  ·  rule_snapshot=LOCKED'
  },
  {
    code: '03 / AUDIT',
    tag: '安全审计与工单',
    headline: '独立密钥，独立会话，敏感操作逐笔留痕',
    detail: '管理端与小程序令牌物理隔离，数据导出与注销工单按保留策略自动巡检。',
    trace: 'AUDIT  token_domain=ADMIN_ONLY  ·  session_revoke=IMMEDIATE'
  },
  {
    code: '04 / INSIGHT',
    tag: '全局运营总览',
    headline: '从投递漏斗到解析健康度，一屏掌握作战台态势',
    detail: '聚合今日新增、解析成功率、规则命中分布与待办工单。',
    trace: 'PULSE  overview. window=24h  ·  health_check=OK'
  }
]
const sceneIndex = ref(0)
const stageCanvas = ref(null)
let sceneTimer = null
let stopStage = null

/**
 * 左侧背景短片（Canvas 合成）：
 *   1. 三团缓慢漂移的柔光（翡翠绿 / 暖米白 / 青石绿），营造镜头景深；
 *   2. 4 条正弦流光丝带，像「录入 → 解析 → 匹配 → 投递」的管线在流动；
 *   3. 若干发光脉冲沿丝带推进，外加漂浮微粒。
 * 不依赖视频文件，0 体积、无文字乱码；开启「减少动态效果」时只画一帧静态画面。
 */
function startStage(canvas, reducedMotion) {
  const ctx = canvas.getContext('2d')
  if (!ctx) return () => {}

  let width = 0
  let height = 0
  let dpr = 1
  let rafId = 0
  const pointer = { x: 0.5, y: 0.5, tx: 0.5, ty: 0.5 }

  const orbs = [
    { x: 0.2, y: 0.26, r: 0.48, color: [15, 157, 88], alpha: 0.24, sx: 0.31, sy: 0.23, phase: 0.2 },
    { x: 0.78, y: 0.68, r: 0.52, color: [24, 118, 96], alpha: 0.2, sx: 0.22, sy: 0.29, phase: 1.9 },
    { x: 0.52, y: 0.18, r: 0.36, color: [228, 220, 196], alpha: 0.09, sx: 0.27, sy: 0.19, phase: 3.6 },
    { x: 0.16, y: 0.84, r: 0.42, color: [15, 157, 88], alpha: 0.16, sx: 0.18, sy: 0.26, phase: 4.8 }
  ]

  const ribbons = [
    { baseY: 0.28, amp: 0.075, freq: 1.35, speed: 0.55, color: 'rgba(62, 214, 138, 0.26)', width: 1.5 },
    { baseY: 0.46, amp: 0.09, freq: 1.05, speed: -0.42, color: 'rgba(244, 245, 241, 0.14)', width: 1.1 },
    { baseY: 0.63, amp: 0.065, freq: 1.6, speed: 0.38, color: 'rgba(15, 157, 88, 0.3)', width: 1.8 },
    { baseY: 0.78, amp: 0.05, freq: 1.9, speed: -0.31, color: 'rgba(167, 232, 196, 0.16)', width: 1 }
  ]

  const pulses = Array.from({ length: 7 }, (_, index) => ({
    ribbon: index % ribbons.length,
    progress: (index * 0.17) % 1,
    speed: 0.055 + (index % 3) * 0.018,
    size: index % 2 === 0 ? 3.2 : 2.2
  }))

  const motes = Array.from({ length: 34 }, (_, index) => ({
    x: ((index * 73) % 100) / 100,
    y: ((index * 41) % 100) / 100,
    r: 0.7 + (index % 4) * 0.45,
    vx: (((index % 5) - 2) * 0.003),
    vy: -0.006 - (index % 4) * 0.003,
    alpha: 0.14 + (index % 5) * 0.07,
    phase: index * 0.7
  }))

  function resize() {
    const rect = canvas.getBoundingClientRect()
    width = Math.max(1, rect.width)
    height = Math.max(1, rect.height)
    dpr = Math.min(window.devicePixelRatio || 1, 2)
    canvas.width = Math.round(width * dpr)
    canvas.height = Math.round(height * dpr)
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  }

  function ribbonY(ribbon, u, t) {
    const parallax = (pointer.y - 0.5) * 22
    const wave1 = Math.sin(u * Math.PI * 2 * ribbon.freq + t * ribbon.speed) * (height * ribbon.amp)
    const wave2 = Math.cos(u * Math.PI * 3.2 - t * ribbon.speed * 0.7) * (height * ribbon.amp * 0.38)
    return height * ribbon.baseY + wave1 + wave2 + parallax * (ribbon.baseY - 0.5)
  }

  function drawFrame(now) {
    const t = now * 0.001
    pointer.x += (pointer.tx - pointer.x) * 0.04
    pointer.y += (pointer.ty - pointer.y) * 0.04

    ctx.clearRect(0, 0, width, height)

    // 底色暗角：压住四周，把视觉中心留给标题与手机
    const base = ctx.createLinearGradient(0, 0, width, height)
    base.addColorStop(0, '#0a0d10')
    base.addColorStop(0.52, '#0d1514')
    base.addColorStop(1, '#080a0d')
    ctx.fillStyle = base
    ctx.fillRect(0, 0, width, height)

    // 1) 漂移柔光团
    ctx.save()
    ctx.globalCompositeOperation = 'screen'
    const minSide = Math.max(width, height)
    for (const orb of orbs) {
      const ox = (orb.x + Math.sin(t * orb.sx + orb.phase) * 0.09 + (pointer.x - 0.5) * 0.05) * width
      const oy = (orb.y + Math.cos(t * orb.sy + orb.phase) * 0.09 + (pointer.y - 0.5) * 0.05) * height
      const radius = orb.r * minSide
      const grad = ctx.createRadialGradient(ox, oy, 0, ox, oy, radius)
      const [r, g, b] = orb.color
      grad.addColorStop(0, `rgba(${r}, ${g}, ${b}, ${orb.alpha})`)
      grad.addColorStop(0.48, `rgba(${r}, ${g}, ${b}, ${orb.alpha * 0.38})`)
      grad.addColorStop(1, `rgba(${r}, ${g}, ${b}, 0)`)
      ctx.fillStyle = grad
      ctx.beginPath()
      ctx.arc(ox, oy, radius, 0, Math.PI * 2)
      ctx.fill()
    }
    ctx.restore()

    // 2) 斜向光束（缓慢扫过背景，像投影仪穿过薄雾）
    ctx.save()
    ctx.translate(width * 0.52, height * 0.42)
    ctx.rotate(-0.38 + Math.sin(t * 0.18) * 0.04)
    const beam = ctx.createLinearGradient(0, -height * 0.45, 0, height * 0.45)
    beam.addColorStop(0, 'rgba(15, 157, 88, 0)')
    beam.addColorStop(0.45, 'rgba(72, 219, 148, 0.045)')
    beam.addColorStop(0.55, 'rgba(244, 245, 241, 0.035)')
    beam.addColorStop(1, 'rgba(15, 157, 88, 0)')
    ctx.fillStyle = beam
    ctx.fillRect(-width, -height * 0.45, width * 2, height * 0.9)
    ctx.restore()

    // 3) 流光丝带 + 下方薄雾填充
    const steps = 44
    for (const ribbon of ribbons) {
      ctx.beginPath()
      for (let i = 0; i <= steps; i++) {
        const u = i / steps
        const x = u * width
        const y = ribbonY(ribbon, u, t)
        if (i === 0) ctx.moveTo(x, y)
        else ctx.lineTo(x, y)
      }
      ctx.strokeStyle = ribbon.color
      ctx.lineWidth = ribbon.width
      ctx.shadowColor = 'rgba(15, 157, 88, 0.35)'
      ctx.shadowBlur = 12
      ctx.stroke()
      ctx.shadowBlur = 0
    }

  // 4) 沿丝带推进的流光脉冲（不要画成炸开的绿球，只留柔和的线条高光和细小核心）
    for (const pulse of pulses) {
      const ribbon = ribbons[pulse.ribbon]
      const u = (pulse.progress + t * pulse.speed) % 1
      const x = u * width
      const y = ribbonY(ribbon, u, t)

      // 渐变长拖尾：沿丝带向后铺一段柔光
      const tailStartU = Math.max(0, u - 0.14)
      const tailGrad = ctx.createLinearGradient(tailStartU * width, y, x, y)
      tailGrad.addColorStop(0, 'rgba(52, 211, 131, 0)')
      tailGrad.addColorStop(0.75, 'rgba(92, 232, 162, 0.28)')
      tailGrad.addColorStop(1, 'rgba(232, 255, 242, 0.72)')

      ctx.beginPath()
      const tailSteps = 16
      for (let k = 0; k <= tailSteps; k++) {
        const curU = tailStartU + ((u - tailStartU) * k) / tailSteps
        const bx = curU * width
        const by = ribbonY(ribbon, curU, t)
        if (k === 0) ctx.moveTo(bx, by)
        else ctx.lineTo(bx, by)
      }
      ctx.strokeStyle = tailGrad
      ctx.lineWidth = pulse.size * 0.72
      ctx.lineCap = 'round'
      ctx.stroke()

      // 克制的柔光晕 + 1.6px 亮芯
      const glow = ctx.createRadialGradient(x, y, 0, x, y, pulse.size * 3.6)
      glow.addColorStop(0, 'rgba(236, 255, 244, 0.65)')
      glow.addColorStop(0.35, 'rgba(52, 211, 131, 0.22)')
      glow.addColorStop(1, 'rgba(15, 157, 88, 0)')
      ctx.fillStyle = glow
      ctx.beginPath()
      ctx.arc(x, y, pulse.size * 3.6, 0, Math.PI * 2)
      ctx.fill()

      ctx.fillStyle = 'rgba(245, 255, 249, 0.85)'
      ctx.beginPath()
      ctx.arc(x, y, 1.5, 0, Math.PI * 2)
      ctx.fill()
    }

    // 5) 漂浮微粒
    for (const mote of motes) {
      const mx = ((mote.x + t * mote.vx) % 1 + 1) % 1 * width
      const my = ((mote.y + t * mote.vy) % 1 + 1) % 1 * height
      const twinkle = 0.55 + 0.45 * Math.sin(t * 1.6 + mote.phase)
      ctx.fillStyle = `rgba(232, 245, 237, ${(mote.alpha * twinkle).toFixed(3)})`
      ctx.beginPath()
      ctx.arc(mx, my, mote.r, 0, Math.PI * 2)
      ctx.fill()
    }

    // 四周暗角，保证白色大标题和底部状态栏清晰可读
    const vignette = ctx.createRadialGradient(
      width * 0.42,
      height * 0.48,
      minSide * 0.12,
      width * 0.5,
      height * 0.5,
      minSide * 0.78
    )
    vignette.addColorStop(0, 'rgba(8, 10, 13, 0)')
    vignette.addColorStop(1, 'rgba(6, 8, 10, 0.62)')
    ctx.fillStyle = vignette
    ctx.fillRect(0, 0, width, height)

    if (!reducedMotion) {
      rafId = window.requestAnimationFrame(drawFrame)
    }
  }

  function onPointerMove(event) {
    const rect = canvas.getBoundingClientRect()
    if (!rect.width || !rect.height) return
    pointer.tx = Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width))
    pointer.ty = Math.min(1, Math.max(0, (event.clientY - rect.top) / rect.height))
  }

  resize()
  drawFrame(performance.now())
  window.addEventListener('resize', resize)
  window.addEventListener('pointermove', onPointerMove, { passive: true })

  return () => {
    if (rafId) window.cancelAnimationFrame(rafId)
    window.removeEventListener('resize', resize)
    window.removeEventListener('pointermove', onPointerMove)
  }
}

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
      mfaTicket.value = data.mfa_ticket
      mfaCode.value = ''
      mfaStep.value = true
      error.value = ''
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

async function submitMfa() {
  if (submitting.value) {
    return
  }
  error.value = ''
  submitting.value = true
  try {
    const data = await request('/admin/auth/mfa/verify', {
      method: 'POST',
      body: { mfa_ticket: mfaTicket.value, code: mfaCode.value.trim() }
    })
    setTokens(data.access_token, data.refresh_token)
    setProfile(data.profile)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/overview'
    await router.replace(redirect)
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '动态码校验失败，请重试'
    submitting.value = false
  }
}

function backToPassword() {
  mfaStep.value = false
  mfaTicket.value = ''
  mfaCode.value = ''
  error.value = ''
  loadCaptcha()
}

onMounted(() => {
  loadCaptcha()
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  if (stageCanvas.value) {
    stopStage = startStage(stageCanvas.value, reducedMotion)
  }
  // 尊重系统的「减少动态效果」：开启时停在第一幕，不自动轮播
  if (reducedMotion) {
    return
  }
  sceneTimer = setInterval(() => {
    sceneIndex.value = (sceneIndex.value + 1) % SCENES.length
  }, 4200)
})

onBeforeUnmount(() => {
  if (sceneTimer) {
    clearInterval(sceneTimer)
  }
  if (stopStage) {
    stopStage()
  }
})
</script>

<template>
  <div class="login">
    <!-- 左侧：品牌海报 + 动态流光背景 + 小程序实机预览 -->
    <section class="poster">
      <canvas ref="stageCanvas" class="poster-stage" aria-hidden="true"></canvas>

      <header class="poster-head">
        <span class="mark">OD</span>
        <span class="wordmark">OfferDesk</span>
        <span class="version">OPS · v0.1</span>
      </header>

      <div class="poster-body">
        <div class="poster-copy">
          <p class="eyebrow">
            <span class="eyebrow-dot"></span>
            <span>运营管理后台 · OPS CONSOLE</span>
          </p>

          <h1 class="hero-title" aria-label="OfferDesk">
            <span class="hero-word">OfferDesk</span>
            <span class="hero-sub">求职投递作战台 · 运营中枢</span>
          </h1>

          <p class="lede">
            投递、简历、规则与审计的管理侧。账号与令牌和小程序完全独立。
          </p>

          <!-- 动态轮播的焦点宣言：随下方 4 个能力节点同步切换 -->
          <div class="spotlight">
            <Transition name="scene-swap" mode="out-in">
              <div :key="SCENES[sceneIndex].code" class="spotlight-inner">
                <div class="spotlight-meta">
                  <span class="spotlight-code">{{ SCENES[sceneIndex].code }}</span>
                  <span class="spotlight-tag">{{ SCENES[sceneIndex].tag }}</span>
                </div>
                <p class="spotlight-headline">{{ SCENES[sceneIndex].headline }}</p>
                <p class="spotlight-detail">{{ SCENES[sceneIndex].detail }}</p>
                <p class="spotlight-trace">
                  <span class="trace-prompt">$</span>
                  <span class="trace-text">{{ SCENES[sceneIndex].trace }}</span>
                  <span class="trace-caret" aria-hidden="true"></span>
                </p>
              </div>
            </Transition>
          </div>

          <!-- 4 个能力进度轨：可点击切换，当前项底部流光进度条推进 -->
          <div class="rail" role="tablist" aria-label="管理端核心模块">
            <button
              v-for="(scene, index) in SCENES"
              :key="scene.code"
              type="button"
              class="rail-item"
              :class="{ 'is-active': index === sceneIndex }"
              @click="sceneIndex = index"
            >
              <span class="rail-code">{{ scene.code }}</span>
              <span class="rail-name">{{ scene.tag }}</span>
              <span class="rail-bar"><i></i></span>
            </button>
          </div>
        </div>
      </div>

      <footer class="poster-foot">
        <span class="status"><i></i>{{ environmentLabel }}</span>
        <span class="mono">接口 {{ apiHost }}</span>
      </footer>
    </section>

    <!-- 右侧：登录表单 -->
    <section class="panel">
      <form class="form" @submit.prevent="mfaStep ? submitMfa() : submit()">
        <div class="form-head">
          <h2>{{ mfaStep ? '二次验证' : '管理员登录' }}</h2>
          <p>{{ mfaStep ? '请输入 Authenticator 中的 6 位动态码' : '仅限受控流程创建的运营账号。' }}</p>
        </div>

        <p v-if="error" class="alert">{{ error }}</p>

        <template v-if="!mfaStep">
          <div class="field">
            <label for="login-email">账号</label>
            <input
              id="login-email"
              v-model="email"
              type="text"
              autocomplete="username"
              placeholder="offerdesk"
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
        </template>

        <template v-else>
          <div class="field">
            <label for="login-mfa">6 位动态码</label>
            <input
              id="login-mfa"
              v-model="mfaCode"
              type="text"
              inputmode="numeric"
              autocomplete="one-time-code"
              maxlength="6"
              placeholder="000000"
            />
          </div>

          <button class="submit" type="submit" :disabled="submitting || mfaCode.trim().length !== 6">
            {{ submitting ? '校验中…' : '验证并登录' }}
          </button>

          <button class="link-button" type="button" @click="backToPassword">返回账号密码登录</button>

          <p class="hint">
            动态码每 30 秒更新一次；连续输错会计入登录失败次数，5 次后锁定 15 分钟。
          </p>
        </template>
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

.poster-stage {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  z-index: 0;
  pointer-events: none;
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

.poster > :not(.poster-stage) {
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
  display: flex;
  align-items: center;
  min-height: 0;
}

.poster-copy {
  width: 100%;
  max-width: 660px;
}

.eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  margin: 0 0 18px;
  padding: 5px 12px 5px 9px;
  border: 1px solid rgba(116, 242, 176, 0.2);
  border-radius: 999px;
  background: rgba(15, 157, 88, 0.08);
  color: rgba(226, 245, 234, 0.78);
  font-size: 11px;
  letter-spacing: 0.2em;
  backdrop-filter: blur(6px);
}

.eyebrow-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #3ed68a;
  box-shadow: 0 0 10px #3ed68a;
  animation: pulse-dot 2.2s ease-in-out infinite;
}

.hero-title {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

/* 主标题：金属米白底 + 翡翠高光扫掠 */
.hero-word {
  display: inline-block;
  font-family: 'Songti SC', 'STSong', 'SimSun', Georgia, serif;
  font-size: clamp(54px, 6vw, 86px);
  font-weight: 700;
  line-height: 0.96;
  letter-spacing: -0.035em;
  background: linear-gradient(
    112deg,
    #f5f7f3 0%,
    #f5f7f3 38%,
    #8ff0be 49%,
    #ffffff 55%,
    #d6e8dd 66%,
    #f5f7f3 100%
  );
  background-size: 240% 100%;
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
  filter: drop-shadow(0 14px 34px rgba(0, 0, 0, 0.45));
  animation: title-sheen 7.5s cubic-bezier(0.4, 0, 0.2, 1) infinite;
}

.hero-sub {
  font-family: inherit;
  font-size: clamp(15px, 1.45vw, 19px);
  font-weight: 500;
  letter-spacing: 0.16em;
  color: rgba(214, 234, 222, 0.72);
}

.lede {
  margin: 18px 0 0;
  max-width: 36em;
  color: rgba(244, 245, 241, 0.58);
  font-size: 14px;
  line-height: 1.85;
}

/* 动态焦点卡：承接轮播文字、模糊切入切出与终端状态行 */
.spotlight {
  position: relative;
  margin-top: 28px;
  padding: 20px 22px 18px;
  border: 1px solid rgba(255, 255, 255, 0.1);
  border-left: 2px solid #3ed68a;
  border-radius: 14px;
  background: linear-gradient(
    135deg,
    rgba(18, 28, 25, 0.72) 0%,
    rgba(11, 16, 18, 0.48) 100%
  );
  box-shadow:
    0 24px 48px -24px rgba(0, 0, 0, 0.65),
    0 0 0 1px rgba(116, 242, 176, 0.05) inset;
  backdrop-filter: blur(10px);
}

.spotlight-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}

.spotlight-code {
  font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
  font-size: 11px;
  letter-spacing: 0.12em;
  color: #6ce5a6;
}

.spotlight-tag {
  padding: 2px 8px;
  border-radius: 4px;
  background: rgba(62, 214, 138, 0.12);
  color: rgba(232, 250, 239, 0.88);
  font-size: 11px;
  letter-spacing: 0.06em;
}

.spotlight-headline {
  margin: 0;
  color: #f6f8f5;
  font-size: clamp(17px, 1.6vw, 21px);
  font-weight: 600;
  letter-spacing: -0.01em;
  line-height: 1.45;
}

.spotlight-detail {
  margin: 8px 0 0;
  color: rgba(244, 245, 241, 0.62);
  font-size: 13px;
  line-height: 1.75;
}

.spotlight-trace {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 14px 0 0;
  padding-top: 12px;
  border-top: 1px dashed rgba(255, 255, 255, 0.1);
  font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
  font-size: 11.5px;
  letter-spacing: 0.04em;
  color: rgba(167, 232, 196, 0.78);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.trace-prompt {
  color: #3ed68a;
  font-weight: 700;
}

.trace-caret {
  display: inline-block;
  width: 6px;
  height: 13px;
  background: #6ce5a6;
  vertical-align: -2px;
  animation: caret-blink 1.05s steps(2, start) infinite;
}

/* 轮播切换：轻微上浮 + 高斯模糊消散 */
.scene-swap-enter-active,
.scene-swap-leave-active {
  transition:
    opacity 0.38s cubic-bezier(0.22, 0.7, 0.24, 1),
    transform 0.38s cubic-bezier(0.22, 0.7, 0.24, 1),
    filter 0.38s cubic-bezier(0.22, 0.7, 0.24, 1);
}

.scene-swap-enter-from {
  opacity: 0;
  transform: translateY(10px);
  filter: blur(5px);
}

.scene-swap-leave-to {
  opacity: 0;
  transform: translateY(-8px);
  filter: blur(5px);
}

/* 底部 4 个能力节点导轨 */
.rail {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
  margin-top: 16px;
}

.rail-item {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 5px;
  padding: 10px 12px 9px;
  border: 1px solid rgba(255, 255, 255, 0.08);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.025);
  color: rgba(244, 245, 241, 0.48);
  text-align: left;
  cursor: pointer;
  transition:
    border-color 0.22s ease,
    background-color 0.22s ease,
    color 0.22s ease,
    transform 0.22s ease;
}

.rail-item:hover {
  border-color: rgba(116, 242, 176, 0.28);
  background: rgba(15, 157, 88, 0.08);
  color: rgba(244, 245, 241, 0.82);
  transform: translateY(-1px);
}

.rail-item.is-active {
  border-color: rgba(116, 242, 176, 0.42);
  background: rgba(15, 157, 88, 0.13);
  color: #f4f5f1;
}

.rail-code {
  font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
  font-size: 10px;
  letter-spacing: 0.1em;
  color: inherit;
  opacity: 0.72;
}

.rail-item.is-active .rail-code {
  color: #6ce5a6;
  opacity: 1;
}

.rail-name {
  font-size: 12px;
  font-weight: 500;
  letter-spacing: 0.02em;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.rail-bar {
  position: relative;
  width: 100%;
  height: 2px;
  margin-top: 3px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.1);
  overflow: hidden;
}

.rail-bar i {
  display: block;
  width: 100%;
  height: 100%;
  background: linear-gradient(90deg, #15a35c, #8ff0be);
  transform: scaleX(0);
  transform-origin: left center;
}

.rail-item.is-active .rail-bar i {
  animation: rail-progress 4.2s linear forwards;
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

.link-button {
  width: 100%;
  margin-top: 12px;
  border: none;
  background: transparent;
  color: var(--text-muted);
  font-size: 12.5px;
  cursor: pointer;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.link-button:hover {
  color: var(--text);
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

@keyframes title-sheen {
  0%,
  18% {
    background-position: 100% 50%;
  }
  62%,
  100% {
    background-position: 0% 50%;
  }
}

@keyframes pulse-dot {
  0%,
  100% {
    transform: scale(1);
    opacity: 0.95;
  }
  50% {
    transform: scale(1.35);
    opacity: 0.5;
  }
}

@keyframes caret-blink {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0;
  }
}

@keyframes rail-progress {
  from {
    transform: scaleX(0);
  }
  to {
    transform: scaleX(1);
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
  .captcha-img,
  .hero-word,
  .eyebrow-dot,
  .trace-caret,
  .rail-item.is-active .rail-bar i {
    animation: none;
  }

  .scene-swap-enter-active,
  .scene-swap-leave-active {
    transition: none;
  }
}

/* ---------------------------------------------------------- 窄屏 */
@media (max-width: 1100px) {
  .rail {
    grid-template-columns: repeat(2, minmax(0, 1fr));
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

  .hero-word {
    font-size: clamp(42px, 10vw, 56px);
  }

  .poster-foot {
    display: none;
  }

  .panel {
    padding: 32px 24px 56px;
  }
}
</style>
