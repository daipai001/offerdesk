// 管理端 UI 走查：用无头 Chrome 实际点一遍后台页面并截图。
//
// 前置：
//   1) 后端与 `frontend/admin-web` 的 Vite dev server 都在运行；
//   2) 管理员账号可用，且验证码 debug-code 已打开（脚本直接用 API 换令牌，不依赖人眼看图）；
//   3) 本机装有 Chrome（可用 OFFERDESK_CHROME 指定路径）。
//
// 环境变量：
//   OFFERDESK_API_BASE     默认 http://127.0.0.1:8080
//   OFFERDESK_APP_BASE     默认 http://localhost:5173
//   OFFERDESK_ADMIN_EMAIL  默认 offerdesk
//   OFFERDESK_ADMIN_PASSWORD（必填）
//   OFFERDESK_CHROME       默认 C:\Program Files\Google\Chrome\Application\chrome.exe
//   OFFERDESK_TEST_USER_ID 默认 58（用户管理/工单用例使用的演示用户）
//   OFFERDESK_SHOTS_DIR    默认 ./screenshots（截图输出目录）
//
// 用法：npm install && npm run walk
//
// 副作用：会新建并撤销一张删除工单、临时改一次系统设置的 timeout_seconds（随后改回），
// 并创建/删除一个只读管理员；不会动真实业务数据。

const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const API = process.env.OFFERDESK_API_BASE || 'http://127.0.0.1:8080';
const APP = process.env.OFFERDESK_APP_BASE || 'http://localhost:5173';
const EMAIL = process.env.OFFERDESK_ADMIN_EMAIL || 'offerdesk';
const PASSWORD = process.env.OFFERDESK_ADMIN_PASSWORD || '';
const CHROME = process.env.OFFERDESK_CHROME || 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe';
const USER_ID = process.env.OFFERDESK_TEST_USER_ID || '1';
const SHOTS = process.env.OFFERDESK_SHOTS_DIR || path.join(__dirname, 'screenshots');

if (!PASSWORD) {
  console.error('缺少 OFFERDESK_ADMIN_PASSWORD');
  process.exit(1);
}
if (!fs.existsSync(SHOTS)) fs.mkdirSync(SHOTS, { recursive: true });

const results = [];
function check(name, ok, info) {
  results.push({ name, ok: !!ok, info: info || '' });
  console.log(`${ok ? '[PASS]' : '[FAIL]'} ${name}${ok ? '' : '  ' + (info || '')}`);
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function api(method, p, body, token) {
  const res = await fetch(API + p, {
    method,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    },
    body: body ? JSON.stringify(body) : undefined
  });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch (e) { /* csv */ }
  return { status: res.status, json, text };
}

const crypto = require('crypto');
const MFA_SECRET = process.env.OFFERDESK_MFA_SECRET || '';

function totp(secret) {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  const value = String(secret || '').toUpperCase().replace(/=|\s/g, '');
  let buffer = 0;
  let bits = 0;
  const bytes = [];
  for (const ch of value) {
    const digit = alphabet.indexOf(ch);
    if (digit < 0) throw new Error('invalid MFA secret');
    buffer = (buffer << 5) | digit;
    bits += 5;
    if (bits >= 8) {
      bits -= 8;
      bytes.push((buffer >> bits) & 0xff);
    }
  }
  const counter = Math.floor(Date.now() / 30000);
  const data = Buffer.alloc(8);
  data.writeBigUInt64BE(BigInt(counter));
  const hash = crypto.createHmac('sha1', Buffer.from(bytes)).update(data).digest();
  const offset = hash[hash.length - 1] & 0x0f;
  const binary = ((hash[offset] & 0x7f) << 24)
    | ((hash[offset + 1] & 0xff) << 16)
    | ((hash[offset + 2] & 0xff) << 8)
    | (hash[offset + 3] & 0xff);
  return String(binary % 1000000).padStart(6, '0');
}

async function login(email, password) {
  const cap = await api('GET', '/admin/auth/captcha');
  if (!cap.json || !cap.json.data || !cap.json.data.debug_code) {
    throw new Error('验证码未返回 debug_code：请在后端本地配置里打开 offerdesk.admin.captcha.debug-code');
  }
  const r = await api('POST', '/admin/auth/login', {
    email, password, captcha_id: cap.json.data.captcha_id, captcha_code: cap.json.data.debug_code
  });
  if (r.status !== 200) throw new Error('login failed: ' + r.text);
  if (r.json.data && r.json.data.mfa_required) {
    if (!MFA_SECRET) throw new Error('测试管理员已开启 MFA，请设置 OFFERDESK_MFA_SECRET');
    const v = await api('POST', '/admin/auth/mfa/verify', {
      mfa_ticket: r.json.data.mfa_ticket,
      code: totp(MFA_SECRET)
    });
    if (v.status !== 200) throw new Error('mfa verify failed: ' + v.text);
    return v.json.data;
  }
  return r.json.data;
}

const pageErrors = [];
let currentPage = '';

function track(page) {
  page.on('console', (msg) => { if (msg.type() === 'error') pageErrors.push(`[${currentPage}] console: ${msg.text()}`); });
  page.on('pageerror', (err) => pageErrors.push(`[${currentPage}] pageerror: ${err.message}`));
  page.on('requestfailed', (req) => pageErrors.push(`[${currentPage}] requestfailed: ${req.url()} ${req.failure() && req.failure().errorText}`));
  page.on('dialog', async (d) => { try { await d.accept(); } catch (e) { /* 已关闭 */ } });
}

async function shot(page, name) {
  await page.screenshot({ path: path.join(SHOTS, name + '.png') });
}

async function clickByText(page, selector, text) {
  const handles = await page.$$(selector);
  for (const h of handles) {
    const t = await h.evaluate((el) => el.textContent.replace(/\s+/g, ''));
    if (t.includes(text.replace(/\s+/g, ''))) {
      await h.click();
      return true;
    }
  }
  return false;
}

async function hasText(page, text) {
  return page.evaluate((t) => document.body.innerText.includes(t), text);
}

async function setTokens(page, access, refresh) {
  await page.evaluate((a, r) => {
    localStorage.setItem('offerdesk.admin.token', a);
    localStorage.setItem('offerdesk.admin.refresh', r);
  }, access, refresh);
}

(async () => {
  const main = await login(EMAIL, PASSWORD);
  const mainToken = main.access_token;
  const browser = await puppeteer.launch({
    executablePath: CHROME,
    headless: true,
    args: ['--no-sandbox', '--disable-dev-shm-usage', '--window-size=1440,900']
  });

  try {
    const page = await browser.newPage();
    await page.setViewport({ width: 1440, height: 900 });
    track(page);

    currentPage = 'login';
    await page.goto(APP + '/login', { waitUntil: 'domcontentloaded' });
    await page.waitForSelector('#login-captcha', { timeout: 15000 });
    await sleep(600);
    check('登录页渲染：账号/口令/验证码输入框', await hasText(page, 'OfferDesk') && await page.evaluate(() => !!document.querySelector('#login-captcha')));
    await shot(page, '01-login');

    await setTokens(page, main.access_token, main.refresh_token);

    currentPage = 'overview';
    await page.goto(APP + '/overview', { waitUntil: 'domcontentloaded' });
    await page.waitForSelector('.wall', { timeout: 15000 });
    await sleep(1800);
    check('总览大屏渲染：成功率主指标 + 图表', await hasText(page, '成功率') && !!(await page.$('svg.chart')));
    await shot(page, '02-overview');

    currentPage = 'users';
    await page.goto(APP + '/users', { waitUntil: 'domcontentloaded' });
    await page.waitForSelector('table.grid tbody tr', { timeout: 15000 });
    await sleep(800);
    check('用户列表有数据行', (await page.evaluate(() => document.querySelectorAll('table.grid tbody tr').length)) >= 1);
    await page.type('input[type="search"]', 'o');
    await clickByText(page, 'button.btn', '查询');
    await sleep(1200);
    check('用户搜索可用', (await page.evaluate(() => document.querySelectorAll('table.grid tbody tr').length)) >= 1);
    await shot(page, '03-users-search');
    await clickByText(page, 'button.btn', '重置');
    await sleep(1200);
    await clickByText(page, 'button.btn--small', '详情');
    await page.waitForSelector('.el-drawer', { timeout: 10000 });
    await sleep(900);
    check('用户详情抽屉打开', await hasText(page, '状态'));
    await shot(page, '04-user-detail');
    await clickByText(page, 'button', '关闭');
    await sleep(500);

    currentPage = 'settings';
    await page.goto(APP + '/settings', { waitUntil: 'domcontentloaded' });
    await page.waitForSelector('input[type="number"]', { timeout: 15000 });
    await sleep(900);
    check('设置页渲染功能开关与模型配置', await hasText(page, '功能开关') && await hasText(page, '模型配置'));
    await shot(page, '05-settings');

    const settings = await api('GET', '/admin/settings', null, mainToken);
    const origTimeout = settings.json.data.model.timeoutSeconds;
    const probe = origTimeout === 121 ? 122 : 121;
    const setNumber = async (value) => page.evaluate((v) => {
      const field = Array.from(document.querySelectorAll('label.field'))
        .find((label) => label.textContent.includes('单次请求超时'));
      const el = field && field.querySelector('input[type="number"]');
      if (!el) return false;
      el.value = String(v);
      el.dispatchEvent(new Event('input', { bubbles: true }));
      return true;
    }, value);
    await setNumber(probe);
    await clickByText(page, 'button.btn', '保存设置');
    await sleep(1500);
    const savedMsg = await hasText(page, '设置已保存');
    const afterSave = await api('GET', '/admin/settings', null, mainToken);
    check('设置保存并持久化', savedMsg && afterSave.json.data.model.timeoutSeconds === probe, 'backend=' + afterSave.json.data.model.timeoutSeconds);
    await shot(page, '06-settings-saved');
    await setNumber(origTimeout);
    await clickByText(page, 'button.btn', '保存设置');
    await sleep(1200);
    const restored = await api('GET', '/admin/settings', null, mainToken);
    check('设置已改回原值', restored.json.data.model.timeoutSeconds === origTimeout, 'backend=' + restored.json.data.model.timeoutSeconds);

    // 工单：新建一张冷静期工单，在页面上点「撤销申请」
    const del = await api('POST', `/admin/users/${USER_ID}/deletions`, { reason: 'ui-walk' }, mainToken);
    if (del.status !== 201) {
      check('创建冷静期工单（UI 撤销用例前置）', false, del.text);
    } else {
      const delId = del.json.data.id;
      currentPage = 'requests';
      await page.goto(APP + '/requests', { waitUntil: 'domcontentloaded' });
      await page.waitForSelector('button.tab', { timeout: 15000 });
      await sleep(700);
      check('导出工单页有数据', (await page.evaluate(() => document.querySelectorAll('table.grid tbody tr').length)) >= 1);
      await clickByText(page, 'button.tab', '删除工单');
      await sleep(1200);
      await clickByText(page, 'button.btn--small', '详情');
      await page.waitForSelector('.el-drawer', { timeout: 10000 });
      await sleep(900);
      const hasCancel = await clickByText(page, 'button.btn', '撤销申请');
      check('冷静期工单显示「撤销申请」按钮', hasCancel);
      await shot(page, '07-request-detail');
      if (hasCancel) {
        await page.waitForSelector('.el-message-box', { timeout: 5000 });
        await clickByText(page, '.el-message-box button', '确定');
        await sleep(1800);
        const canceled = await api('GET', '/admin/requests/deletions/' + delId, null, mainToken);
        const user = await api('GET', '/admin/users/' + USER_ID, null, mainToken);
        check('UI 撤销后工单 CANCELED', canceled.json.data.status === 'CANCELED', 'status=' + canceled.json.data.status);
        check('UI 撤销后账号 ACTIVE', user.json.data.status === 'ACTIVE', 'status=' + user.json.data.status);
        check('抽屉状态刷新为已取消', await hasText(page, '已取消'));
        await shot(page, '08-request-canceled');
      }
      await clickByText(page, 'button', '关闭');
      await sleep(400);
    }

    currentPage = 'parses';
    await page.goto(APP + '/parses', { waitUntil: 'domcontentloaded' });
    await page.waitForSelector('table.grid tbody tr', { timeout: 15000 }).catch(() => { });
    await sleep(900);
    check('解析任务列表有数据', (await page.evaluate(() => document.querySelectorAll('table.grid tbody tr').length)) >= 1);
    await shot(page, '09-parses');

    currentPage = 'audit';
    await page.goto(APP + '/audit', { waitUntil: 'domcontentloaded' });
    await page.waitForSelector('table.grid tbody tr', { timeout: 15000 }).catch(() => { });
    await sleep(900);
    check('审计列表有数据', (await page.evaluate(() => document.querySelectorAll('table.grid tbody tr').length)) >= 1);
    await shot(page, '10-audit');

    currentPage = 'matches';
    await page.goto(APP + '/matches', { waitUntil: 'domcontentloaded' });
    await sleep(1200);
    check('匹配页可加载', await hasText(page, '匹配质量'));
    await shot(page, '11-matches');

    currentPage = 'rules';
    await page.goto(APP + '/rules', { waitUntil: 'domcontentloaded' });
    await sleep(1200);
    check('规则页可加载', await hasText(page, '规则与词典'));
    await shot(page, '12-rules');

    // 只读角色：写操作按钮应禁用/隐藏
    currentPage = 'admin';
    const stamp = new Date().toTimeString().slice(0, 8).replace(/:/g, '');
    const viewerEmail = `ui.viewer.${stamp}@offerdesk.local`;
    const created = await api('POST', '/admin/admins',
      { email: viewerEmail, display_name: 'UI Viewer', password: 'T3st-Admin-2026', roles: ['OPS_VIEWER'] }, mainToken);
    check('创建只读管理员', created.status === 201, 'status=' + created.status);
    const viewerLogin = await login(viewerEmail, 'T3st-Admin-2026');
    const ctx = browser.createBrowserContext ? await browser.createBrowserContext() : await browser.createIncognitoBrowserContext();
    const vpage = await ctx.newPage();
    await vpage.setViewport({ width: 1440, height: 900 });
    track(vpage);
    await vpage.goto(APP + '/login', { waitUntil: 'domcontentloaded' });
    await setTokens(vpage, viewerLogin.access_token, viewerLogin.refresh_token);

    currentPage = 'viewer-settings';
    await vpage.goto(APP + '/settings', { waitUntil: 'domcontentloaded' });
    await vpage.waitForSelector('input[type="number"]', { timeout: 15000 });
    await sleep(900);
    const saveDisabled = await vpage.evaluate(() => {
      const btn = Array.from(document.querySelectorAll('button')).find((b) => b.textContent.includes('保存设置'));
      return btn ? btn.disabled : false;
    });
    check('只读管理员：保存按钮禁用', saveDisabled);
    await shot(vpage, '13-viewer-settings');

    currentPage = 'viewer-requests';
    await vpage.goto(APP + '/requests', { waitUntil: 'domcontentloaded' });
    await vpage.waitForSelector('button.tab', { timeout: 15000 });
    await sleep(800);
    await clickByText(vpage, 'button.btn--small', '详情');
    await sleep(1200);
    const ops = await vpage.evaluate(() => {
      const text = document.body.innerText;
      return { retry: text.includes('重试生成'), deliver: text.includes('标记已交付'), approve: text.includes('批准清理') };
    });
    check('只读管理员看不到工单操作按钮', !ops.retry && !ops.deliver && !ops.approve, JSON.stringify(ops));
    await shot(vpage, '14-viewer-request-detail');

    await api('DELETE', '/admin/admins/' + created.json.data.id, null, mainToken);
    await ctx.close();
  } finally {
    await browser.close();
  }

  const fails = results.filter((r) => !r.ok);
  console.log('\n=== SUMMARY ===');
  console.log(`PASS=${results.length - fails.length} FAIL=${fails.length} TOTAL=${results.length}`);
  if (pageErrors.length) {
    console.log(`--- browser errors (${pageErrors.length}) ---`);
    pageErrors.slice(0, 20).forEach((e) => console.log(e));
  } else {
    console.log('browser errors: none');
  }
  console.log('shots: ' + SHOTS);
  if (fails.length) process.exitCode = 2;
})();
