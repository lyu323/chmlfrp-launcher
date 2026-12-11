/**
 * 启动器社区后端 · Cloudflare Worker
 * ------------------------------------------------------------------
 * 用 GitHub Issues 当数据库：
 *   Issue            = 帖子（label community + community:<分类>）
 *   Issue Comment    = 回复
 *   Reaction "+1"    = 点赞
 *   Issue 作者/时间   = 作者/发布时间
 *
 * 为什么需要这一层：GitHub REST API 的写操作必须带 token，
 * 把 token 塞进 APK 等于公开它（反编译即可拿到，任何人都能刷帖/删帖）。
 * 所以 token 只放在 Worker 的环境变量里，App 只访问 Worker 的公开 API。
 *
 * 环境变量（Cloudflare Dashboard → Workers → Settings → Variables）：
 *   GITHUB_TOKEN   必填，fine-grained PAT，仅授权目标仓库 Issues 读写
 *   GITHUB_REPO    必填，形如 lyu323/unified-launcher
 *   COMMUNITY_KEY  可选，写入接口的共享密钥；留空则不校验（只读公开）
 *   MAX_POST_BODY  可选，正文上限，默认 4000
 *
 * 部署：Workers → Create → 粘贴本文件 → 配置变量 → Deploy
 *       把 https://<name>.<subdomain>.workers.dev 填进 App「设置 → 社区后端」。
 */

const CATS = ["教程", "问答", "反馈", "闲聊", "公告"];
const LABEL_PREFIX = "community:";
const LIMIT = { title: 80, body: 4000, reply: 1500, author: 24 };

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, X-Community-Key, Authorization",
  "Access-Control-Max-Age": "86400",
};

function json(data, status = 200, extra = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      ...CORS,
      ...extra,
    },
  });
}
function fail(msg, status = 400) { return json({ ok: false, error: msg }, status); }

function clean(s, max) {
  if (typeof s !== "string") return "";
  return s.replace(/\r/g, "").trim().slice(0, max);
}
function validCat(c) { return CATS.includes(c) ? c : "闲聊"; }
function esc(s) {
  return String(s == null ? "" : s)
    .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;").replace(/'/g, "&#39;");
}

const GH = "https://api.github.com";
async function gh(env, path, method = "GET", body) {
  const h = {
    "Accept": "application/vnd.github+json",
    "User-Agent": "launcher-community-worker",
    "Authorization": "Bearer " + env.GITHUB_TOKEN,
  };
  if (body !== undefined) h["Content-Type"] = "application/json";
  const r = await fetch(GH + path, {
    method,
    headers: h,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await r.text();
  let data;
  try { data = JSON.parse(text); } catch (e) { data = { message: text.slice(0, 300) }; }
  if (!r.ok) {
    const e = new Error("GitHub " + r.status + ": " + (data.message || "unknown"));
    e.status = r.status;
    throw e;
  }
  return { data, headers: r.headers };
}
function repoPath(env, tail) {
  return "/repos/" + env.GITHUB_REPO.replace(/^\/+|\/+$/g, "") + tail;
}

/** Issue → 统一帖子结构（与客户端 CommunityStore.Post 对齐）。 */
function toPost(issue, comments) {
  const labels = (issue.labels || []).map(l => (typeof l === "string" ? l : l.name));
  let cat = "闲聊";
  for (const l of labels) if (l.startsWith(LABEL_PREFIX)) { cat = l.slice(LABEL_PREFIX.length); break; }
  let author = issue.user && issue.user.login ? issue.user.login : "匿名";
  let body = issue.body || "";
  const m = body.match(/^\[author\]([^\n]{1,40})\n/);
  if (m) { author = m[1]; body = body.slice(m[0].length); }
  const replies = (comments || []).map(c => {
    let a = c.user && c.user.login ? c.user.login : "匿名";
    let b = c.body || "";
    const mm = b.match(/^\[author\]([^\n]{1,40})\n/);
    if (mm) { a = mm[1]; b = b.slice(mm[0].length); }
    return {
      id: "c" + c.id,
      body: b,
      author: a,
      at: new Date(c.created_at).getTime(),
      guest: true,
    };
  });
  return {
    id: "gh_" + issue.number,
    number: issue.number,
    title: issue.title || "",
    body,
    author,
    cat: validCat(cat),
    at: new Date(issue.created_at).getTime(),
    up: new Date(issue.updated_at).getTime(),
    likes: (issue.reactions && issue.reactions["+1"]) || 0,
    views: (issue.comments || 0) + 1,
    pinned: labels.includes("pinned"),
    official: labels.includes("official"),
    remote: true,
    guest: false,
    liked: false,
    url: issue.html_url,
    replies,
  };
}

/** 极简内存限流：Worker 无状态，仅防单实例突发；真正防刷请上 Cloudflare Rate Limiting。 */
const buckets = new Map();
function rateOk(ip) {
  const now = Date.now();
  const k = ip || "?";
  const b = (buckets.get(k) || []).filter(t => now - t < 60000);
  if (b.length >= 12) { buckets.set(k, b); return false; }
  b.push(now); buckets.set(k, b);
  if (buckets.size > 5000) for (const [kk, vv] of buckets) if (!vv.length) buckets.delete(kk);
  return true;
}
function needKey(req, env) {
  if (!env.COMMUNITY_KEY) return null;
  const got = req.headers.get("X-Community-Key") || "";
  if (got !== env.COMMUNITY_KEY) return "共享密钥不正确";
  return null;
}
function clientIp(req) {
  return req.headers.get("CF-Connecting-IP") || req.headers.get("X-Forwarded-For") || "?";
}

async function readJson(req) {
  try { return await req.json(); } catch (e) { return {}; }
}

export default {
  async fetch(req, env) {
    if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
    const u = new URL(req.url);
    const p = u.pathname.replace(/\/+$/, "") || "/";

    if (!env.GITHUB_TOKEN || !env.GITHUB_REPO) {
      return fail("后端未配置 GITHUB_TOKEN / GITHUB_REPO", 503);
    }

    try {
      // ---------------------------------------------------------------- 读
      if (req.method === "GET" && p === "/api/health") {
        return json({ ok: true, mode: "github-issues", repo: env.GITHUB_REPO,
                      writes: !!env.COMMUNITY_KEY ? "key-required" : "open",
                      time: Date.now() });
      }
      if (req.method === "GET" && p === "/api/config") {
        return json({ ok: true, repo: env.GITHUB_REPO, categories: ["全部", ...CATS],
                      limits: LIMIT, label: "community" });
      }
      if (req.method === "GET" && p === "/api/posts") {
        const { data } = await gh(env,
          repoPath(env, "/issues?labels=community&state=open&per_page=100&sort=created&direction=desc"));
        let out = (Array.isArray(data) ? data : []).filter(x => !x.pull_request).map(x => toPost(x, []));
        const cat = u.searchParams.get("cat"), q = (u.searchParams.get("q") || "").toLowerCase();
        if (cat && cat !== "全部") out = out.filter(x => x.cat === cat);
        if (q) out = out.filter(x => (x.title + " " + x.body + " " + x.author).toLowerCase().includes(q));
        const sort = u.searchParams.get("sort") || "new";
        if (sort === "hot") out.sort((a, b) => b.likes - a.likes);
        else if (sort === "replies") out.sort((a, b) => b.replies.length - a.replies.length);
        else out.sort((a, b) => b.up - a.up);
        out.sort((a, b) => (a.pinned === b.pinned ? 0 : a.pinned ? -1 : 1));
        return json({ ok: true, posts: out, count: out.length, source: "github-issues" });
      }
      const detail = p.match(/^\/api\/posts\/(\d+)$/);
      if (req.method === "GET" && detail) {
        const n = detail[1];
        const i = await gh(env, repoPath(env, "/issues/" + n));
        const c = await gh(env, repoPath(env, "/issues/" + n + "/comments?per_page=100"));
        return json({ ok: true, post: toPost(i.data, Array.isArray(c.data) ? c.data : []) });
      }
      if (req.method === "GET" && (p === "/" || p === "/api/docs")) {
        return json({ ok: true, name: "启动器社区 API", version: 1,
          endpoints: ["GET /api/health", "GET /api/config", "GET /api/posts",
                      "GET /api/posts/:id", "POST /api/posts",
                      "POST /api/posts/:id/replies", "POST /api/posts/:id/like"],
          docs: "https://github.com/" + env.GITHUB_REPO + "/blob/main/backend/README.md" });
      }

      // ---------------------------------------------------------------- 写
      if (req.method === "POST") {
        const keyErr = needKey(req, env);
        if (keyErr) return fail(keyErr, 401);
        if (!rateOk(clientIp(req))) return fail("请求太频繁，请一分钟后再试", 429);

        if (p === "/api/posts") {
          const b = await readJson(req);
          const title = clean(b.title, LIMIT.title);
          const body = clean(b.body, Number(env.MAX_POST_BODY) || LIMIT.body);
          const author = clean(b.author, LIMIT.author) || "访客";
          if (!title || !body) return fail("标题和正文不能为空");
          const cat = validCat(b.cat);
          const labels = ["community", LABEL_PREFIX + cat];
          const r = await gh(env, repoPath(env, "/issues"), "POST", {
            title,
            body: "[author]" + author + "\n\n" + body + "\n\n---\n*由启动器社区发布*",
            labels,
          });
          return json({ ok: true, post: toPost(r.data, []), number: r.data.number }, 201);
        }
        const replyM = p.match(/^\/api\/posts\/(\d+)\/replies$/);
        if (replyM) {
          const b = await readJson(req);
          const body = clean(b.body, LIMIT.reply);
          const author = clean(b.author, LIMIT.author) || "访客";
          if (!body) return fail("回复不能为空");
          const r = await gh(env, repoPath(env, "/issues/" + replyM[1] + "/comments"), "POST",
            { body: "[author]" + author + "\n\n" + body });
          return json({ ok: true, reply: { id: "c" + r.data.id, body, author,
                        at: new Date(r.data.created_at).getTime(), guest: true } }, 201);
        }
        const likeM = p.match(/^\/api\/posts\/(\d+)\/like$/);
        if (likeM) {
          await gh(env, repoPath(env, "/issues/" + likeM[1] + "/reactions"), "POST",
            { content: "+1" });
          return json({ ok: true, liked: true });
        }
      }

      return fail("未知接口 " + req.method + " " + p, 404);
    } catch (e) {
      return json({ ok: false, error: String(e.message || e),
                    status: e.status || 500 }, e.status && e.status < 500 ? e.status : 502);
    }
  },
};
