// 生成 42 个独立 HTML 页面 + 流程目录 index.html
// 每页：显示原型图 + 推荐主路径 + 分支跳转 + 前后翻页 + 返回目录
const fs=require('fs'),path=require('path');
const PAGES=path.join(__dirname,'pages');
fs.mkdirSync(PAGES,{recursive:true});

const S=[
['p00-login','微信登录 / 数据使用说明','登录与首次使用',['p01-empty','p02-import']],
['p01-empty','新用户空状态','登录与首次使用',['p02-import','p01-todo','p10-me']],
['p02-import','粘贴导入 JD','岗位导入与解析',['p02b-parsing','p03e-jobs-states','p01-todo']],
['p02b-parsing','异步解析进度','岗位导入与解析',['p03-confirm','p03b-duplicate','p03c-fallback','p01-todo']],
['p03-confirm','解析结果确认','岗位导入与解析',['p04-report','p03d-requirement-edit','p03b-duplicate','p03c-fallback']],
['p03b-duplicate','疑似重复岗位确认','岗位导入与解析',['p03-confirm','p03e-jobs-states']],
['p03c-fallback','解析失败 / 规则模式','岗位导入与解析',['p03-confirm','p03d-requirement-edit','p02b-parsing']],
['p03d-requirement-edit','要求项编辑拆分合并','岗位导入与解析',['p04-report','p03-confirm']],
['p03e-jobs-states','岗位库加载/空/失败态','岗位导入与解析',['p02-import','p03-confirm','p01-todo']],
['p04-report','匹配报告','报告与决策',['p04c-decision','p11-combat','p08-resume']],
['p04c-decision','投递 / 暂存 / 放弃决策','报告与决策',['p05b-apply','p05d-stash','p04b-abandon']],
['p04b-abandon','放弃原因选择','报告与决策',['p05d-stash','p04-report']],
['p05-ledger','投递台账','投递与跟进',['p06-detail','p05c-ledger-states','p02-import']],
['p05b-apply','创建投递','投递与跟进',['p05-ledger','p04-report']],
['p05c-ledger-states','台账加载/空/失败态','投递与跟进',['p05-ledger','p05b-apply','p02-import']],
['p05d-stash','暂存列表','投递与跟进',['p04-report','p05b-apply','p04b-abandon']],
['p06-detail','投递详情','投递与跟进',['p06b-status','p07-followup','p08-review-edit','p06c-conflict']],
['p06b-status','状态推进与面试计划','投递与跟进',['p07-followup','p06-detail','p08-review-edit']],
['p06c-conflict','并发版本冲突','投递与跟进',['p06-detail']],
['p07-followup','跟进任务中心','投递与跟进',['p01-todo','p06-detail','p08-review-edit','p12b-permission']],
['p01-todo','首页待办','投递与跟进',['p07-followup','p02-import','p05-ledger','p01c-task-states']],
['p01c-task-states','任务加载/空/失败态','投递与跟进',['p01-todo','p07-followup','p02-import']],
['p08-resume','能力库与证据','能力库与复盘',['p08b-resume-edit']],
['p08b-resume-edit','能力条目编辑','能力库与复盘',['p08-resume']],
['p09-review-result','面试复盘结果','能力库与复盘',['p08-review-edit','p08b-resume-edit','p06-detail']],
['p08-review-edit','复盘编辑','能力库与复盘',['p09-review-result','p06-detail']],
['p10-me','我的 / 账号','我的与数据安全',['p10c-export-progress','p10b-delete','p08-resume','p12-push']],
['p10b-delete','账号删除说明','我的与数据安全',['p10e-delete-pending','p10c-export-progress','p10-me']],
['p10e-delete-pending','冷静期状态','我的与数据安全',['p10-me','p10c-export-progress']],
['p10c-export-progress','数据导出进度','我的与数据安全',['p10d-export-result','p10-me']],
['p10d-export-result','导出结果','我的与数据安全',['p10-me','p10c-export-progress']],
['p11-combat','单岗位作战包（P1）','P1 能力',['p04-report','p05b-apply']],
['p12-push','微信订阅消息（P1）','P1 能力',['p12b-permission','p07-followup']],
['p12b-permission','订阅未授权兜底','P1 能力',['p07-followup','p10-me']],
['w01-ledger','投递台账','用户端 PC 版',['w08-today','w03-jobs','w02-insight','w05-resume','w06-review','w07-settings']],
['w02-insight','数据看板','用户端 PC 版',['w01-ledger','w04-compare']],
['w03-jobs','岗位库','用户端 PC 版',['w04-compare','w01-ledger']],
['w04-compare','岗位对比','用户端 PC 版',['w03-jobs','w05-resume','w01-ledger']],
['w05-resume','简历版本管理','用户端 PC 版',['w06-review','w04-compare','w01-ledger']],
['w06-review','复盘中心','用户端 PC 版',['w05-resume','w02-insight','w01-ledger']],
['w07-settings','设置','用户端 PC 版',['w01-ledger']],
['w08-today','今日任务中心','用户端 PC 版',['w01-ledger','w03-jobs']],
];
const TITLES=Object.fromEntries(S.map(s=>[s[0],s[1]]));
const WEB_VIEW={
  'w01-ledger':'ledger',
  'w02-insight':'insights',
  'w03-jobs':'jobs',
  'w04-compare':'compare',
  'w05-resume':'resume',
  'w06-review':'review',
  'w07-settings':'settings',
  'w08-today':'today'
};
const esc=s=>s.replace(/&/g,'&amp;').replace(/</g,'&lt;');
const scopeOf=id=>id.startsWith('w')?'WEB':/^p1[12](?:-|b)/.test(id)?'P1':'P0';
const FLOWS=[
  ['新用户主流程',['p00-login','p01-empty','p02-import','p02b-parsing','p03-confirm','p04-report','p04c-decision','p05b-apply','p05-ledger','p06-detail','p06b-status','p07-followup','p01-todo']],
  ['解析异常',['p02-import','p02b-parsing',['p03b-duplicate','p03c-fallback']]],
  ['判重结果',['p03b-duplicate','p03-confirm','p04-report']],
  ['降级修复',['p03c-fallback','p03d-requirement-edit','p04-report']],
  ['决策分流',['p04-report','p04c-decision',['p05b-apply','p05d-stash','p04b-abandon']]],
  ['投递闭环',['p05-ledger','p06-detail','p06b-status',['p07-followup','p08-review-edit']]],
  ['异常状态',[['p03e-jobs-states','p05c-ledger-states','p06c-conflict','p01c-task-states']]],
  ['复盘能力',['p06-detail','p08-review-edit','p09-review-result','p08b-resume-edit']],
  ['数据导出',['p10-me','p10c-export-progress','p10d-export-result']],
  ['账号删除',['p10-me','p10b-delete','p10e-delete-pending']],
  ['通知授权',['p10-me','p12-push','p12b-permission','p07-followup']],
  ['Web 导航',['w01-ledger',['w08-today','w03-jobs','w04-compare','w02-insight','w05-resume','w06-review','w07-settings']]],
];

S.forEach(([id,t,group,links],i)=>{
  const isW=id.startsWith('w');
  const scope=scopeOf(id);
  const prev=i>0?S[i-1][0]:null, next=i<S.length-1?S[i+1][0]:null;
  const prevLink=prev?`<a class="mini" href="${prev}.html">‹ 上一屏</a>`:'<span class="mini disabled">‹ 上一屏</span>';
  const nextLink=next?`<a class="mini" href="${next}.html">下一屏 ›</a>`:'<span class="mini disabled">下一屏 ›</span>';
  const btns=links.map((l,index)=>`<a class="jump${index===0?' hot':''}" href="${l}.html" title="${esc(TITLES[l])}">→ ${esc(TITLES[l])}</a>`).join('');
  const html=`<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="UTF-8">
<title>${esc(t)} · OfferDesk 原型 v1.2.1</title>
<style>
:root{--bg:${isW?'#e9e8e2':'#f2f1ec'};--dark:#17181a;--accent:#d8ea4e;--muted:#8a8d91}
*{margin:0;padding:0;box-sizing:border-box;font-family:"PingFang SC","Microsoft YaHei",sans-serif}
body{background:var(--bg);min-height:100vh;display:flex;flex-direction:column;align-items:center}
header{width:100%;background:var(--dark);color:#fff;padding:12px 24px;display:flex;align-items:center;gap:12px;
  position:sticky;top:0;z-index:9}
header .logo{width:30px;height:30px;border-radius:8px;background:var(--accent);color:#111;display:flex;
  align-items:center;justify-content:center;font-weight:800;font-style:italic;font-size:14px}
header h1{font-size:15px;font-weight:600}
header .crumb{font-size:11px;color:#9aa08e}
header .sp{flex:1}
header a.mini{color:#b9bcbe;font-size:12px;text-decoration:none;padding:5px 12px;border:1px solid #3a3b3e;border-radius:16px}
header a.mini:hover{color:#111;background:var(--accent);border-color:var(--accent)}
header .mini.disabled{color:#66686a;padding:5px 12px;border:1px solid #2d2e31;border-radius:16px}
.position{font-size:11px;color:var(--muted);margin-top:2px}
.stage{flex:1;display:flex;align-items:center;justify-content:center;padding:22px;width:100%}
.frame{background:#fff;border-radius:20px;box-shadow:0 14px 50px rgba(0,0,0,.18);overflow:hidden;max-width:100%}
${isW?'.frame{width:min(1060px,94vw)}.frame img{width:100%;display:block}'
     :'.frame{width:402px}.frame img{width:100%;display:block}'}
img{cursor:default}
footer{width:100%;background:#fff;border-top:1px solid #e5e4de;padding:10px 20px 12px;
  display:flex;gap:10px;justify-content:center;align-items:center;flex-wrap:wrap;position:sticky;bottom:0;z-index:9}
.jump-label{font-size:11px;color:var(--muted);margin-right:2px}
a.jump{background:#f4f4ef;border:1px solid #ddddd4;color:#333;text-decoration:none;font-size:13px;
  padding:9px 18px;border-radius:22px;transition:.12s}
a.jump:hover{background:#e9e9df}
a.jump.hot{background:var(--dark);color:var(--accent);font-weight:600;border-color:var(--dark)}
a.jump.hot:hover{background:var(--accent);color:#111}
.meta{text-align:center;font-size:11px;color:var(--muted);padding:0 0 14px}
.pill{display:inline-block;background:var(--dark);color:var(--accent);font-size:10px;
  padding:2px 9px;border-radius:20px;margin-right:8px}
</style>
</head>
<body>
<header>
  <div class="logo">O</div>
  <div><h1>${esc(t)}</h1><div class="crumb">${esc(group)} · ${id}.png · 第 ${i+1} / ${S.length} 屏</div></div>
  <div class="sp"></div>
  ${isW?`<a class="mini" href="../web.html#/${WEB_VIEW[id]}" style="background:var(--accent);color:#111;border-color:var(--accent)">打开可操作版 →</a>`:''}
  ${prevLink}
  <a class="mini" href="../gallery.html">目录</a>
  ${nextLink}
</header>
<div class="stage"><div class="frame"><img src="../png/${id}.png" alt="${esc(t)}" loading="eager"></div></div>
<div class="meta"><span class="pill">${scope==='WEB'?'用户端 PC 版':'小程序 '+scope}</span>原型 v2.1 · 对应 PRD v0.3.10 / 接口 v1.9.1 · 演示数据</div>
<footer><span class="jump-label">从本屏继续</span>${btns}</footer>
</body>
</html>`;
  fs.writeFileSync(path.join(PAGES,id+'.html'),html);
});

// 目录页
const GROUPS=[...new Set(S.map(s=>s[2]))];
const flowLink=id=>`<a href="pages/${id}.html">${id}</a>`;
const flowPart=part=>Array.isArray(part)
  ?`<span class="flowchoice">${part.map(flowLink).join('<em>或</em>')}</span>`
  :flowLink(part);
const flowHtml=FLOWS.map(([label,parts])=>`<div class="flowline"><span class="flowlabel">${label}</span><div class="flowsteps">${
  parts.map(flowPart).join('<i>→</i>')
}</div></div>`).join('');
const gallery=`<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="UTF-8">
<title>OfferDesk 原型 v1.2.1 · 静态设计稿（42 页）</title>
<style>
:root{--dark:#17181a;--accent:#d8ea4e;--muted:#8a8d91;--line:#e5e4de}
*{margin:0;padding:0;box-sizing:border-box;font-family:"PingFang SC","Microsoft YaHei",sans-serif}
body{background:#f2f1ec;color:#17181a}
header{background:var(--dark);color:#fff;padding:22px 32px;display:flex;align-items:center;gap:14px}
.logo{width:40px;height:40px;border-radius:10px;background:var(--accent);color:#111;display:flex;
  align-items:center;justify-content:center;font-weight:800;font-style:italic}
h1{font-size:18px}.ver{font-size:12px;color:#9aa08e;margin-top:2px}
main{max-width:1280px;margin:0 auto;padding:26px}
h2{font-size:15px;margin:26px 0 4px}
h2:first-child{margin-top:0}
h2 .n{font-size:11px;color:var(--muted);font-weight:400;margin-left:8px}
.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(180px,1fr));gap:14px}
a.card{background:#fff;border-radius:14px;border:1px solid var(--line);padding:10px;text-decoration:none;
  color:#17181a;transition:transform .12s,box-shadow .12s;display:block}
a.card:hover{transform:translateY(-3px);box-shadow:0 8px 22px rgba(0,0,0,.12)}
.card img{width:100%;border-radius:8px;display:block}
.card .t{font-size:12.5px;font-weight:600;padding:8px 4px 2px;line-height:1.35}
.card .fn{font-size:10px;color:var(--muted);padding:0 4px 4px}
.pill{position:relative;float:right;top:0;background:var(--dark);color:var(--accent);font-size:10px;
  padding:2px 8px;border-radius:20px}
.flow{background:#fff;border:1px dashed #c9c9bf;border-radius:12px;padding:12px 16px;font-size:12.5px;
  color:#555;line-height:2;margin-top:8px}
.flow b{color:#17181a}
.flowhead{display:flex;justify-content:space-between;align-items:end;gap:16px;margin-bottom:10px}
.flowhead h2{margin:0}
.flowhead p{font-size:11px;color:var(--muted)}
.flowline{display:grid;grid-template-columns:104px 1fr;gap:12px;align-items:start;padding:8px 0;border-top:1px solid #eeece4}
.flowline:first-of-type{border-top:0;padding-top:2px}
.flowlabel{font-size:12px;font-weight:700;line-height:24px;white-space:nowrap}
.flowsteps{display:flex;align-items:center;flex-wrap:wrap;gap:4px}
.flowsteps a{display:inline-block;background:#f4f4ef;border:1px solid #dfded5;border-radius:14px;padding:2px 8px;
  color:#34363a;font:10.5px/18px ui-monospace,SFMono-Regular,Consolas,monospace;text-decoration:none}
.flowsteps a:hover{background:var(--accent);border-color:var(--accent);color:#111}
.flowsteps i{font-style:normal;color:#a3a49f;font-size:10px}
.flowchoice{display:inline-flex;align-items:center;gap:4px;border:1px dashed #d8d6cd;border-radius:16px;padding:2px 5px}
.flowchoice em{font-style:normal;color:#8a8d91;font-size:10px}
.notice{font-size:11px;color:var(--muted);line-height:1.7;margin-top:8px}
</style>
</head>
<body>
<header><div class="logo">O</div>
  <div style="flex:1"><h1>OfferDesk 静态设计稿 · 流程版</h1><div class="ver">原型 v1.2.1 · 42 个独立页面 · 34 个移动端 + 8 个 Web 端 · 用于设计与流程对照</div></div>
  <a class="mini" href="app.html" style="color:#b9bcbe;font-size:12px;text-decoration:none;padding:6px 12px;border:1px solid #3a3b3e;border-radius:16px">进入小程序原型 →</a>
  <a class="mini" href="web.html#/today" style="color:#b9bcbe;font-size:12px;text-decoration:none;padding:6px 12px;border:1px solid #3a3b3e;border-radius:16px">用户端 PC 版</a>
  <a class="mini" href="admin.html#/overview" style="background:var(--accent);color:#111;font-size:12px;text-decoration:none;padding:6px 12px;border:1px solid var(--accent);border-radius:16px;font-weight:700">进入运营管理后台 →</a>
</header>
<main>
<section class="flow">
  <div class="flowhead"><h2>推荐走查路径 <span class="n">点击页面编号直接进入</span></h2><p>每屏底部按钮可继续主路径或测试异常分支</p></div>
  ${flowHtml}
  <div class="notice">走查说明：登录后走主流程；解析阶段分别验证判重、规则降级和要求项编辑；报告后分别验证投递、暂存和放弃；
  投递详情可继续状态推进、并发冲突、复盘和提醒授权。每页左上角“目录”均可返回本页。</div>
</section>
${GROUPS.map(g=>{
  const items=S.filter(s=>s[2]===g);
  const label=g==='用户端 PC 版'?'用户端 PC 版设计稿（非管理后台）':g;
  const hint=g==='用户端 PC 版'?'<div class="notice" style="margin:0 0 10px">运营管理后台是独立入口：顶部“进入运营管理后台”，对应 admin.html。</div>':'';
  return `<h2>${label}<span class="n">${items.length} 页</span></h2>${hint}<div class="grid">`+
  items.map(([id,t])=>{
    const href=WEB_VIEW[id]?`web.html#/${WEB_VIEW[id]}`:`pages/${id}.html`;
    const fn=WEB_VIEW[id]?`${id}.png · 可操作版`:`${id}.png`;
    return `<a class="card" href="${href}"><span class="pill">${scopeOf(id)}</span>
    <img loading="lazy" src="png/${id}.png" alt="${t}"><div class="t">${t}</div><div class="fn">${fn}</div></a>`;
  }).join('')+'</div>';
}).join('')}
</main>
</body>
</html>`;
fs.writeFileSync(path.join(__dirname,'gallery.html'),gallery);
const launcher=`<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<meta http-equiv="refresh" content="0;url=app.html">
<title>OfferDesk · 可操作原型</title>
<style>html,body{height:100%}body{margin:0;display:grid;place-items:center;background:#f1efe8;color:#151515;font-family:"PingFang SC","Microsoft YaHei",sans-serif}a{background:#d9f04f;color:#151515;padding:14px 20px;border-radius:16px;text-decoration:none;font-weight:700}</style>
</head>
<body><a href="app.html">进入 OfferDesk 可操作原型 →</a><script>location.replace('app.html')</script></body>
</html>`;
fs.writeFileSync(path.join(__dirname,'index.html'),launcher);

// 构建时校验：目标页、原型图、编号与分组必须完整对应，避免再次出现死链。
const ids=new Set(S.map(s=>s[0]));
if(ids.size!==S.length)throw new Error('页面编号存在重复');
for(const [id,,,links] of S){
  if(!fs.existsSync(path.join(__dirname,'png',id+'.png')))throw new Error(`缺少原型图：${id}.png`);
  for(const target of links)if(!ids.has(target))throw new Error(`${id} 指向不存在的页面：${target}`);
}
const flattenFlow=parts=>parts.flatMap(part=>Array.isArray(part)?flattenFlow(part):[part]);
for(const [flowLabel,flowParts] of FLOWS){
  for(const flowId of flattenFlow(flowParts))if(!ids.has(flowId))throw new Error(`流程 ${flowLabel} 引用了不存在的页面：${flowId}`);
}
const generated=fs.readdirSync(PAGES).filter(f=>f.endsWith('.html'));
if(generated.length!==S.length)throw new Error(`页面数量不一致：应有 ${S.length}，实际 ${generated.length}`);
const imageCount=fs.readdirSync(path.join(__dirname,'png')).filter(f=>f.endsWith('.png')).length;
if(imageCount!==S.length)throw new Error(`原型图数量不一致：应有 ${S.length}，实际 ${imageCount}`);
const reachableFrom=start=>{
  const seen=new Set([start]),queue=[start];
  while(queue.length){
    const current=queue.shift(),links=S.find(page=>page[0]===current)[3];
    for(const link of links)if(!seen.has(link)){seen.add(link);queue.push(link)}
  }
  return seen;
};
const mobileIds=S.filter(page=>!page[0].startsWith('w')).map(page=>page[0]);
const webIds=S.filter(page=>page[0].startsWith('w')).map(page=>page[0]);
const mobileReached=reachableFrom('p00-login'),webReached=reachableFrom('w01-ledger');
const missing=mobileIds.filter(id=>!mobileReached.has(id)).concat(webIds.filter(id=>!webReached.has(id)));
if(missing.length)throw new Error(`流程存在孤立页面：${missing.join(', ')}`);
console.log(`生成完成：${S.length} 个页面 + gallery.html + index.html 入口；${imageCount} 张原型图；移动端 ${mobileReached.size} 屏可从登录进入，Web ${webReached.size} 屏可从台账进入；全部跳转目标有效。`);
