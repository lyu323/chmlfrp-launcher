# 启动器社区后端（用 GitHub 当后端）

社区帖子不再只存在手机里：这一版补上**后端代码 + 公开 API**，
用 **GitHub Issues 做数据库**、**Cloudflare Workers 做 API 层**，仓库本身就在 GitHub。

```
App / 内置网站
   │  HTTPS JSON
   ▼
Cloudflare Worker（backend/worker.js）   ← token 只放这里
   │  GitHub REST API
   ▼
GitHub Issues / Comments / Reactions    ← 帖子、回复、点赞都看得见、可管理
```

| 内容 | GitHub 里的载体 |
| --- | --- |
| 帖子 | Issue（label `community` + `community:<分类>`） |
| 回复 | Issue Comment |
| 点赞 | Reaction `+1` |
| 分类 | Label |
| 置顶 / 官方 | Label `pinned` / `official` |

## 为什么不是 App 直连 GitHub 写接口

GitHub 写操作必须带 token。**任何放进 APK 的 token 都等于公开**（反编译即可取出，
别人能删帖、刷帖、甚至用你的额度）。所以：

- **读**：公开仓库的 Issues 无需 token，App 可以直连（模式二）。
- **写**：走 Worker 代理，token 放在 Cloudflare 环境变量，永不下发到手机。

## 模式一（推荐）· Worker 代理

1. GitHub → Settings → Developer settings → **Fine-grained personal access tokens**
   → 只对目标仓库授权 **Issues: read and write**，生成 token。
2. Cloudflare Dashboard → Workers & Pages → Create → 新建 Worker，
   把 [`worker.js`](./worker.js) 整个粘进去。
3. Settings → Variables 添加：
   - `GITHUB_TOKEN` = 上一步的 token（建议设成 Secret）
   - `GITHUB_REPO` = `lyu323/chmlfrp-launcher`
   - `COMMUNITY_KEY` = 可选，任意字符串；设置后写接口需带 `X-Community-Key`
   - `MAX_POST_BODY` = 可选，默认 4000
4. Deploy，得到 `https://<name>.<sub>.workers.dev`。
5. App → 设置 → **社区后端 / API** → 模式选「Worker 代理」，Base URL 填这个地址；
   若设了 `COMMUNITY_KEY`，把同样的值填进「共享密钥」；点「测试连接」→「立即同步」。

Cloudflare Workers 免费额度对个人社区足够，不用自己养服务器。

## 模式二 · GitHub Issues 直连（只读 / 调试）

- 模式选「GitHub Issues 直连」，仓库填 `lyu323/chmlfrp-launcher`，token 留空即可**拉取**公开帖子。
- 想从 App 发帖，需要自己填 PAT（只存在本机私有存储）。**仅供调试**，
  正式使用请回到模式一。
- 未认证请求 GitHub 限 **60 次/小时**，带 token 为 **5000 次/小时**；
  Worker 模式不受客户端限流影响。

## API

完整定义见 [`openapi.yaml`](./openapi.yaml)，中文说明见 [`API.md`](./API.md)。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/health` | 健康检查 / 后端模式 |
| GET | `/api/config` | 分类与字数上限 |
| GET | `/api/posts` | 列表（支持 `cat` `q` `sort`） |
| GET | `/api/posts/{id}` | 详情（含回复） |
| POST | `/api/posts` | 发帖 |
| POST | `/api/posts/{id}/replies` | 回复 |
| POST | `/api/posts/{id}/like` | 点赞 |
| GET | `/` | 接口索引 |

统一返回 `{ "ok": true, ... }`；失败为 `{ "ok": false, "error": "..." }`。
全部支持 CORS，OPTIONS 直接 204。

## 安全与边界（如实说）

- Worker 只做**薄适配**：校验长度、分类白名单、按 IP 每分钟 12 次写的软限流、
  可选共享密钥。它**不是账号体系**，没有注册、登录、封禁、审核。
  真要防刷请在 Cloudflare 上再配 Rate Limiting / Turnstile。
- 帖子正文会原样存进 GitHub Issue（公开仓库 = 公开内容），
  **不要在帖子里写密码、token、手机号等敏感信息**。
- 客户端在渲染时对所有字段做 HTML 转义，但 Worker 本身不改写正文。
- App 端始终保留本地 `community.json` 离线缓存：断网时社区照常能看能写，
  联网后同步；发帖失败会标「待同步」，可在设置页重试。
- 远端帖子在 App 里带 `云端` 徽章，本地帖子带 `本机` 徽章，不会互相覆盖。
- 后端代码、API 规范、本文档都随 APK 源码包一起发布，也在本仓库 `backend/` 目录。
