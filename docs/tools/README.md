# 文档工具链

本目录存放「文档 / 契约」相关的工具，与项目运行无关（后端只用 JDK + Maven，小程序只用微信开发者工具）。

## 当前生效的工具

| 工具 | 用途 | 依赖 |
| --- | --- | --- |
| `export-api-contract.ps1` | 从运行中的 SpringDoc 导出用户端与管理端接口契约快照到 `docs/contracts/`（两个 group 各一对 JSON + Markdown） | PowerShell，后端需先启动 |
| `extract-docx-text.ps1` | 把 `.docx` 正文导出为纯文本，便于与代码 / 数据库做一致性对照（只读，不改文档） | PowerShell |
| `docx-patcher/` | Word 交付物的定点修订工具（替换文案、追加章节、补表格行、合并两份文档、按内容源重建手册的任一「部分」、按契约 JSON 生成接口文档），输出新版本文件 | JDK 21 + Maven（Apache POI + Jackson） |
| `manual-src/miniprogram-manual.txt` | 操作手册「小程序」部分的内容源（指令式纯文本），`rebuild-manual` 读它渲染并插入文档 | 无（纯文本） |
| `manual-src/admin-manual.txt` | 操作手册「运营后台」部分的内容源，`rebuild-admin` 读它重建第二部分 | 无（纯文本） |
| `miniprogram-shots/` | 微信开发者工具自动化截图：`seed-data.js` 造演示数据、`capture.js` 逐页截图到 `docs/prototype/png-app/` | Node + `miniprogram-automator`，需开发者工具开启服务端口 |
| `admin-shots/` | 管理端 1440×900 截图（登录 + 8 个模块），供 `rebuild-admin` 使用 | 无（PNG） |
| `career-market-check.sql` | 公共岗位能力库隐私与数据质量自查：公共表字段、重复样本、标题簇计数、孤儿样本、能力统计区间 | MySQL |
| `seed-career-corpus-user.sql` | 创建/恢复专用「职业语料导入」账号，供批量导入真实 JD 使用 | MySQL |
| `import-career-corpus.js` | 批量导入真实 JD（JSON/JSONL），解析后自动写入去标识化公共岗位样本 | Node 18+、后端、JWT 密钥 |
| `career-extraction-review.sql` | 导出岗位要求项 → 能力抽取明细，供人工核对多抽/漏抽/必须加分 | MySQL |
| `seed-career-observed-test.sql` | 临时造 12 个同标题岗位，验证标题簇/方向 ≥10 后的 OBSERVED 切换；执行后需清理并重建 | MySQL |
| `seed-career-cross-industry-review.sql` | 临时造 8 个跨行业岗位，补齐 20 岗位能力抽取验收；执行后需清理并重建 | MySQL |
| `seed-career-eval.sql` | 创建 3 组固定背景的验收账号（前端 / 数据 / 产品），可重复执行 | MySQL |
| `career-eval-check.js` | 调用方向匹配接口，验证三组背景的主线方向是否符合预期 | Node + 后端 + 测试令牌工具 |

## 公共岗位语料导入

```powershell
# 1. 创建专用语料账号（只需一次，可重复执行恢复状态）
mysql --user=root --password=... --database=offerdesk < docs/tools/seed-career-corpus-user.sql

# 2. 准备真实 JD 文件（JSON 数组或 JSONL）
#    {"title":"Java 后端开发工程师","company":"某公司","city":"上海",
#     "salary_range":"20-35K","jd_raw":"岗位职责...任职要求..."}

# 3. 先预览，再导入；user-id 用上一步查询到的 id
$env:CORPUS_USER_ID = "上一步查询到的 id"
node docs/tools/import-career-corpus.js --file ./jds.jsonl --user-id $env:CORPUS_USER_ID --dry-run
node docs/tools/import-career-corpus.js --file ./jds.jsonl --user-id $env:CORPUS_USER_ID
```

导入岗位会走现有解析流程，解析成功后自动写入去标识化公共样本；公共表仍不保存 `user_id`、岗位 ID 或原始 JD。没有真实 JD 时不要用假数据填充，否则会污染方向统计。

## 常用命令

```powershell
# 1. 接口有改动后刷新契约快照
docs/tools/export-api-contract.ps1

# 2. 导出 Word 正文做对照
docs/tools/extract-docx-text.ps1 -Path docs/OfferDesk-接口文档-v1.9.2.docx -Out $env:TEMP/api.txt

# 3. 由契约 JSON 生成接口文档（用户端 + 管理端；模板用当前手册，保留标题样式与页眉页脚）
java -jar target/docx-patcher-1.0.0-shaded.jar new-api-doc ../../docs/contracts/openapi-user.json  ../../OfferDesk-操作手册-v1.19.docx ../../OfferDesk-接口文档-v1.9.7.docx out.log
java -jar target/docx-patcher-1.0.0-shaded.jar new-api-doc ../../docs/contracts/openapi-admin.json ../../OfferDesk-操作手册-v1.19.docx ../../OfferDesk-管理端接口文档-v1.10.docx out.log

# 4. 修订 Word 文档（生成新版本文件，原文件不动）
cd docs/tools/docx-patcher
mvn -q -DskipTests package
java -jar target/docx-patcher-1.0.0.jar fix-api ../../OfferDesk-接口文档-v1.9.2.docx ../../OfferDesk-接口文档-v1.9.3.docx
java -jar target/docx-patcher-1.0.0.jar fix-db  ../../OfferDesk-数据库设计文档-v1.10.docx ../../OfferDesk-数据库设计文档-v1.11.docx
java -jar target/docx-patcher-1.0.0.jar fix-prd ../../OfferDesk-需求文档-v0.3.12.docx ../../OfferDesk-需求文档-v0.3.13.docx

# 5. 合并两份文档（含图片重导入）并按当前实现更新操作手册
java -jar target/docx-patcher-1.0.0.jar merge ../../OfferDesk-原型操作手册-v1.0.docx ../../OfferDesk-后台操作手册-v1.0.docx merged.docx "第二部分 · 运营管理后台操作手册"
java -jar target/docx-patcher-1.0.0.jar fix-manual merged.docx ../../OfferDesk-操作手册-v1.2.docx

# 6. 重建操作手册的小程序部分（实机截图 + 新文案），后台部分原样保留
#    先在微信开发者工具里开启服务端口，跑一遍截图；再重建 Word
node docs/tools/miniprogram-shots/seed-data.js
powershell -File docs/tools/miniprogram-shots/capture.ps1
java -jar target/docx-patcher-1.0.0.jar rebuild-manual ../../docs/tools/manual-src/miniprogram-manual.txt ../../OfferDesk-操作手册-v1.3.docx ../../docs/prototype/png-app ../../OfferDesk-操作手册-v1.4.docx out.log

# 7. 重建操作手册的运营后台部分（真实后台截图 + 新文案），小程序部分原样保留
java -jar target/docx-patcher-1.0.0-shaded.jar rebuild-admin ../../docs/tools/manual-src/admin-manual.txt ../../OfferDesk-操作手册-v1.9.docx ../../docs/tools/admin-shots ../../OfferDesk-操作手册-v1.10.docx out.log

# 8. 只读定位：确认段落 / 表格位置后再改（最后一个参数是日志文件，避免控制台中文乱码）
java -jar target/docx-patcher-1.0.0.jar inspect ../../OfferDesk-数据库设计文档-v1.10.docx "索引与约束" out.log
java -jar target/docx-patcher-1.0.0.jar table   ../../OfferDesk-数据库设计文档-v1.10.docx 0 0 31 out.log
java -jar target/docx-patcher-1.0.0.jar info    ../../OfferDesk-操作手册-v1.3.docx out.log
```

> 传给 `java` 的路径不要含中文：控制台代码页不是 936 时，Java 收不到参数（报 `Unable to access jarfile`）。
> 遇到这种报错，先把 jar / 输入文件 / 图片目录拷到纯 ASCII 的临时目录再执行，产物再拷回来。

## 约定

- Word 文档按版本追加新文件，不覆盖旧版本（`接口文档 v1.8 → v1.9.1 → v1.9.2 → v1.9.3`、`数据库设计文档 v1.9 → v1.10 → v1.11`、`需求文档 v0.3.11 → v0.3.12 → v0.3.13`、`操作手册 v1.1 → … → v1.9 → v1.10`）。
- 操作手册 v1.1 / v1.2 的小程序部分截图来自 HTML 原型，v1.3 起改为**实机小程序截图**：第一部分由 `manual-src/miniprogram-manual.txt` + `rebuild-manual` 生成。v1.4 同步了前端目录改名（`frontend/` → `frontend/user-xcx/`）。
- v1.5 起第二部分（运营后台）改为 **真实管理端** 口径：由 `manual-src/admin-manual.txt` + `rebuild-admin` 生成，截图来自 `admin-shots/`（1440×900，登录 + 8 个模块），旧的原型截图与「localStorage 演示数据」描述已移除。v1.6 同步「清理任务」覆盖日志保留清理，以及管理端 refresh / 退出登录 / 即时吊销的会话行为。v1.7 补充 MFA 说明；v1.8 补充登录图形验证码，并把 MFA 标注为「已实现、界面暂未开放」的预留能力；v1.9 同步规则草稿的行级编辑与 CSV 导入导出；v1.10 补充 CSV 公式注入防护说明。
- `rebuild-manual` 会删除「第二部分」标题之前的全部内容再重建；`rebuild-admin` 相反，保留第一部分、删除第二部分标题及其后内容再重建。修改对应部分只需改内容源，不要直接改 Word。内容源里出现的仓库路径必须与当前目录结构一致。
- 内容源里表格单元格不能包含半角竖线 `|`（它是指令分隔符），需要竖线时用全角 `｜`。
- 接口文档改为**由契约自动生成**：`docs/contracts/openapi-*.json` → `new-api-doc` → `OfferDesk-接口文档-v1.9.7.docx`（用户端）与 `OfferDesk-管理端接口文档-v1.10.docx`（管理端）。`fix-api` 只用于历史版本（v1.8 → v1.9.1 → v1.9.2 → v1.9.3）的定点修补，不再手改接口文档正文。生成的文档会在正文注明契约文件名，因此跑命令时契约要放在名为 `openapi-admin.json` / `openapi-user.json` 的位置。
- 生成接口文档时以当前手册 docx 作模板：只清空正文，保留页面设置、页眉页脚与 Heading 样式；模板里的图片会被当作孤儿图片清理。
- 历史契约（`docs/archive/openapi-user-v1.8.3.yaml`）只用于对照，不再维护。
- 文档修订统一用 `docx-patcher`（Java），不再引入 Python 依赖；历史上的一次性脚本已移除，需要时从 git 历史里取。
