## 第二十三步：UI 精修 + 用 GitHub 做后端 / 公开 API

### 一、按图 277 / 278 / 279 修 UI

- **底部 Dock 不再透内容**：在 `pageHost` 内、页面之上、Dock 之下加一层「透明 → 背景色」的 104dp 渐变护底。内容滚到底自然淡出，Dock 悬浮在干净背景上；图 279 里「使用文档」被 Dock 压住、图 277 底部露出「网站内容」标题的问题消失。Dock 与顶部三段导航胶囊、刷新圆钮全部改成完全不透明 + 淡粉描边，Dock 切换加了轻微回弹动画。
  **注意**：护底是 `pageHost` 的子 View，不改变 `rootView` 的子 View 顺序，因此 `OnApplyWindowInsetsListener` 里对 Dock / 日志条 / 刷新钮的索引调整继续有效。
- **按钮不再折行**：`btn()` 统一 `setSingleLine(true)` + `Ellipsize.END`，字号 13→12、左右留白 11dp→5dp；「复制地址 / 复制地·址」改「复制」，「打开社区网页 /community」改「社区网页」，「社区发帖」改「去发帖」。
- **帖子详情弹窗换成统一圆角卡片风格**：改用项目已有的 `cardDialog`（粉白渐变、强调圆点标题、副标题、自带滚动与 60% 屏高上限、粉色页脚按钮），替换图 278 那套系统默认 AlertDialog（白底 + 青绿「关闭」+ 底部大留白）。标题栏直接显示「【分类】作者 · 时间 · 赞」，页脚一个粉色「关闭」。

### 二、后端代码 + API（都在 GitHub 仓库 `backend/` 目录）

社区不再只是本机 `community.json`。新增一套**用 GitHub 当后端**的方案：

```
App / 内置网站 ──HTTPS JSON──> Cloudflare Worker ──GitHub REST──> Issues / Comments / Reactions
```

| 文件 | 内容 |
| --- | --- |
| `backend/worker.js` | 可直接粘贴部署的 Cloudflare Worker，7 个接口 + CORS + 校验 + 软限流 |
| `backend/openapi.yaml` | OpenAPI 3.0.3 完整规范（路径 / 参数 / Schema / 错误码） |
| `backend/API.md` | 中文接口说明、字段映射、错误码 |
| `backend/README.md` | 架构、PAT 申请、Worker 部署、两种模式、限流与安全边界 |
| `backend/wrangler.toml.example` | 部署模板（token 用 `wrangler secret put`，不提交） |

数据映射：**Issue = 帖子**（label `community` + `community:<分类>`）、**Issue Comment = 回复**、**Reaction `+1` = 点赞**、`pinned` / `official` label = 置顶 / 官方。

API：`GET /api/health`、`GET /api/config`、`GET /api/posts`（支持 cat / q / sort）、`GET /api/posts/{id}`、`POST /api/posts`、`POST /api/posts/{id}/replies`、`POST /api/posts/{id}/like`。统一 `{ok:true,...}` / `{ok:false,error:"..."}`。

**为什么写操作必须走 Worker**：GitHub 写接口要 token，**任何塞进 APK 的 token 都等于公开**（反编译即可拿到，别人能删帖刷帖）。所以 token 只放 Worker 环境变量，App 只访问公开 API；Worker 另支持可选 `X-Community-Key` 共享密钥、每 IP 每分钟 12 次写软限流、标题 80 / 正文 4000 / 回复 1500 / 昵称 24 字上限与分类白名单。

### 三、客户端 `CommunityApi.java`

- **两种模式**：`Worker 代理`（推荐）/ `GitHub Issues 直连`（公开读无需 token，写需自备 PAT，仅调试）。Base URL 强制 `https://`（Android 高版本禁明文）。
- **本地优先**：`CommunityStore` 仍是主副本；`mergeRemote()` 按 id 合并远端帖，保留本机点赞态、绝不覆盖「我的」帖。断网 / 未配置 / 写失败都不影响本地发帖。
- **待同步**：发帖失败标 `pending`，卡片带「待同步」徽章，设置页「重试待同步」批量补推；云端帖带「云端」徽章。
- 回复、点赞对 `gh_` 前缀的云端帖会同步到 GitHub（本地动作先落盘，不阻塞 UI）。
- 设置页新增「社区后端 / API」分组：启用开关、模式切换、Base URL / 仓库 / Token / 共享密钥（密码型，只存本机）、保存配置、测试连接、立即同步、重试待同步、API 文档、打开社区、状态行（模式 / 上次同步 / 远端数 / 待同步数 / 上次错误）。
- 帖子广场顶部新增云端状态条（同步 / 后端设置），「我的」页加重试与云端同步，「发现」页加 API 文档卡。

### 保留不动
底部六页 Dock、功能页三段导航、社区帖子广场 / 我的 / 发现、访客留言开关、只读下载站（文件仍只读）、单隧道单通知、链路真相统一状态源、多 Host 探活与去抖、凭据保险箱与 OAuth 自动续期、ROM 保活引导、**Manifest 组件数与权限逐字节不变**、资源图标、内核二进制、签名证书。

### 边界（如实说）
- **默认不启用云端**：不填 Base URL 时社区行为与上一版完全一致，纯本地。要真正多人同步，必须自己部署 Worker 或填 PAT —— 代码、文档、模板都给齐了，但**本仓库没有托管任何可直连的后端服务**，也不代持任何 token。
- Worker 是薄适配层，**不是账号体系**：没有注册 / 登录 / 审核 / 封禁；公开仓库的 Issue 是公开内容，别在帖子里写密码或 token。深度防刷请再配 Cloudflare Rate Limiting / Turnstile。
- GitHub 未认证读限 60 次/小时、认证 5000 次/小时；Worker 模式不受客户端限流影响。
- **未做联网真机回归**：后端部署、PAT 权限、跨设备发帖都需要按 README 实测一遍。装上先看 UI（按钮不折行、Dock 不透字、帖子详情圆角卡），再设置页填 Worker 地址 → 测试连接 → 立即同步。

版本 3.6.28（versionCode 52）。
