# 社区 API 中文说明

Base URL 默认是自己部署的 Worker 地址，且**必须是 https**（Android 高版本默认禁止明文 HTTP）。

## 通用

- 请求 / 响应均为 `application/json; charset=utf-8`。
- 成功：`{ "ok": true, ... }`；失败：`{ "ok": false, "error": "原因" }`。
- 写接口可选请求头 `X-Community-Key: <COMMUNITY_KEY>`；Worker 未配置该变量时可省略。
- 所有响应带 `Access-Control-Allow-Origin: *`，`OPTIONS` 返回 204。
- 写接口按来源 IP 软限流 **12 次 / 分钟**，超限返回 429。
- 字数上限：标题 80、正文 4000、回复 1500、昵称 24；分类白名单
  `教程 / 问答 / 反馈 / 闲聊 / 公告`，其它值自动归到「闲聊」。

## GET /api/health

```json
{ "ok": true, "mode": "github-issues", "repo": "lyu323/chmlfrp-launcher",
  "writes": "open", "time": 1765440000000 }
```

`writes` 为 `open` 表示未设共享密钥，`key-required` 表示写接口要带 key。

## GET /api/config

```json
{ "ok": true, "repo": "lyu323/chmlfrp-launcher",
  "categories": ["全部","教程","问答","反馈","闲聊","公告"],
  "limits": { "title": 80, "body": 4000, "reply": 1500, "author": 24 },
  "label": "community" }
```

## GET /api/posts

Query：`cat`（分类，默认全部）、`q`（标题/正文/作者模糊搜索）、
`sort`（`new` 最新 / `hot` 最热 / `replies` 最多回复）。

```json
{ "ok": true, "count": 2, "source": "github-issues",
  "posts": [{
    "id": "gh_42", "number": 42, "title": "公网访问报页面不存在",
    "body": "检查 custom_domains ...", "author": "机主",
    "cat": "教程", "at": 1765400000000, "up": 1765400000000,
    "likes": 3, "views": 9, "pinned": false, "official": false,
    "remote": true, "url": "https://github.com/lyu323/chmlfrp-launcher/issues/42",
    "replies": []
  }] }
```

列表接口的 `replies` 为空数组（省一次请求）；要完整回复请调详情接口。
`id` 前缀 `gh_` 表示来自 GitHub，客户端据此与本机帖子区分。

## GET /api/posts/{id}

`{id}` 是 Issue number（纯数字）。返回 `{ "ok": true, "post": { ...Post, replies: [...] } }`。

## POST /api/posts

```json
{ "title": "标题", "body": "正文", "author": "昵称", "cat": "问答" }
```

返回 201 `{ "ok": true, "post": {...}, "number": 42 }`。
服务端会创建带 `community` 与 `community:问答` 标签的 Issue，
正文首行写入 `[author]昵称` 标记，App 拉取时还原成作者字段。

## POST /api/posts/{id}/replies

```json
{ "body": "回复内容", "author": "昵称" }
```

返回 201 `{ "ok": true, "reply": { "id": "c123", ... } }`。

## POST /api/posts/{id}/like

无 body，返回 `{ "ok": true, "liked": true }`。
底层给 Issue 加一个 `+1` Reaction，重复点赞由 GitHub 去重。

## 错误码

| 状态 | 含义 |
| --- | --- |
| 400 | 标题/正文为空、参数不合法 |
| 401 | `X-Community-Key` 不匹配 |
| 404 | 接口不存在 |
| 429 | 触发软限流 |
| 502 | GitHub API 报错（token 失效、仓库不存在、权限不足） |
| 503 | Worker 未配置 `GITHUB_TOKEN` / `GITHUB_REPO` |

## 客户端字段映射

`Post` 与 App 内 `CommunityStore.Post` 对齐：`id / title / body / author / cat /
at / up / likes / views / pinned / official / remote / replies`。
App 额外保留 `mine`（本机发布）、`pending`（待同步）、`liked`（本机点赞态）三个本地字段，
不会写回 GitHub。
