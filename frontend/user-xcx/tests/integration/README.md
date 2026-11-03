# `OfferDesk` 小程序前端集成测试

用 `miniprogram-automator` 驱动微信开发者工具里的真实小程序，再配合本地后端做前端集成验证。测试覆盖的是「页面真的渲染、点击真的生效」，不是纯函数单测。

## 覆盖范围

| 文件 | 覆盖内容 |
| --- | --- |
| `resume.test.js` | 我的能力页加载、简历版本列表、切换到另一个内容不同的版本再切回、快捷删除的确认弹窗（取消不删数据） |
| `job-detail.test.js` | 岗位详情公司/岗位名、解析状态与解析来源（外部 AI / 本地规则）、要求项数量与接口一致 |
| `job-picker.test.js` | 三级岗位选择器：首屏只展示职业大类，选大类后进入方向，选方向后用选择框选岗位并展示岗位级缺口；空方向给出导入入口 |
| `career.test.js` | 职业方向页：系统建议前三个方向、方向卡切换、岗位选择框和缺口卡、常见能力弹层不展示频率、从方向页带入大类与方向进入岗位选择器 |
| `profile.test.js` | 用户画像：目标岗位族从职业大类选择、职级自动判断、点选和取消岗位族 |
| `tasks.test.js` | 已完成任务能打开只读详情，展示结果、备注和完成时间，不再出现「已完成」空提示 |
| `ai-features.test.js` | 「我的」页 AI 授权状态、`哪里用了 AI` 入口、AI 使用说明页的 AI / 规则边界 |
| `login-prefill.test.js` | 退出后重新打开「确认登录信息」弹层，昵称和头像回显上次资料 |

## 前置条件

1. **后端已启动**：`http://127.0.0.1:8080`，数据库里保留测试账号 user 58 的数据。
2. **测试数据**：
   - 当前简历至少有两个版本，不要求版本名必须是 `v1`/`v2`；如果两个版本的内容不同，测试会额外校验切换后的内容；
   - 岗位 `79` 已解析，有要求项；测试会按接口返回动态校验，但仍需要岗位存在。
3. **微信开发者工具已打开本项目**（`frontend/user-xcx`），并且已经安装依赖：

   ```powershell
   npm install
   ```

4. **启动自动化端口**（保持终端不要关）：

   ```powershell
   npm run automation:start
   ```

   等看到 `auto` 后，端口 `9420` 会进入监听状态。默认命令是：

   ```powershell
   cli.bat auto --project <repo>/frontend/user-xcx --auto-port 9420 --trust-project
   ```

   如果开发者工具安装路径不同，直接改 `scripts/start-automation.ps1` 或手动执行上面的命令。

## 运行

```powershell
npm run test:integration
```

`node --test` 会串行执行八个测试文件。每个文件自己连接、注入令牌、跑完恢复现场，所以在同一个自动化会话里重复运行是安全的。

## 环境变量

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `OFFERDESK_AUTOMATION_WS` | `ws://127.0.0.1:9420` | 自动化 WebSocket 地址，端口冲突时改这里 |
| `OFFERDESK_API_BASE_URL` | `http://127.0.0.1:8080/api/v1` | 测试直接调后端 API 校验数据用；真机联调时改成局域网地址 |
| `OFFERDESK_TEST_USER_ID` | `58` | 测试账号 |
| `OFFERDESK_TEST_JWT_SECRET` | 从 `backend/config/application-local.yml` 读取 | 本地测试令牌密钥；没有本地配置时用它兜底 |
| `OFFERDESK_TEST_JOB_ID` | `79` | 岗位详情测试用的岗位 id |

测试令牌是本地直接按后端 `JwtService` 的 HS256 规则签发的，不经过微信登录。这样测试不依赖微信授权码，也能稳定复现。

## 为什么不用 `automator.launch`

本机是中文版开发者工具 + 中文项目路径，`automator.launch` 对 `cliPath` 的解析会失败（`Failed to launch wechat web devTools`）。改为手动执行 `cli.bat auto`，再用 `automator.connect({ wsEndpoint })` 连接，稳定且更容易排查。

## 注意

- 不要在正式环境跑：测试会直接调用测试账号 user 58 的接口，并切换简历版本。
- 版本切换测试会先记录当前版本，结束后切回；如果中途被强制中断，可在「我的能力 → 版本记录」里手动切回，或直接调用 `POST /api/v1/resume/versions/{id}/switch`。
- 删除测试只点「取消」，不会真的删除能力条目。
- `wx.showModal` 在测试里被 mock 成可观测、默认取消的实现，测试结束会恢复；如果单独调试某个用例，注意不要把它改成默认确认。
