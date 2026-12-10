## 第十一步：登录收起 / 官方详情 / 节点真实数据

### 1. OAuth 浏览器登录后「账号登录」不自己消失（图1）
`AlertDialog` 之前只是 show() 完就丢引用，OAuth 回调成功只刷新数据、没关窗。
现在保存 `loginDlg` 引用 + `setOnDismissListener` 清空；成功换到令牌后调 `dismissLogin()`，
粘贴令牌 / 粘贴 authtoken 成功也一起关掉后面的弹窗。

### 2. 启动按钮像被裁 + 刷新钮压内容
- 固定刷新钮从**右下**移到**右上**（`Gravity.TOP|RIGHT`，跟随状态栏安全区），
  不再盖住隧道卡的 ▶启动 / ⋮ / 连接地址。深色提示回到 Dock 上方。
- 启动胶囊改固定 38dp 高、`includeFontPadding=false`、19dp 全圆角、垂直居中，
  不再出现半截被切的观感。

### 3. 点隧道卡 → 图3 那样底部详情卡（全部官方真实字段）
- 整卡可点（内部启动/⋮/域名仍各自响应），弹出底部圆角白卡 + 顶部小横条 + 可滚动内容
- 数据来自官方 `/tunnel` 单条原始响应（19 个字段）：
  `node + ip` / `localip:nport` / `dorp`（可复制）/ `ap` 传输协议 / `state` / `nodestate` /
  `uptime` 上次启动 / `encryption`·`compression` / `client_version` / `cur_conns` /
  `today_traffic_in·out`。**打开时后台再拉一次官方 `/tunnel` 并重绘**，不是空壳。
  官方没有「上次离线」字段，就不画这一行，改画真实的隧道/节点状态。
- 「检测域名 DNS 解析」是真 `InetAddress.getByName()`，解析到什么显示什么，失败给原因
- CPO 卡无官方详情接口，只显示本机 `cpolar.yml` 真实配置并注明来源，不编字段

### 4. 我的页（图2）
- 改**自适应网格**：短值 3 列一行；长值下移独占整行，或「长值(2 份宽)+短值(1 份宽)」2 列
- **隧道限制修正为 `2 / 4`**：按官方面板口径 `tunnnelCount` = 当前已创建、`tunnel` = 上限，
  并加数值大小兜底；缺当前值用真实隧道列表长度
- `9999-09-09T…` 会员到期直接显示「永久」，不再占一整行
- 注册时间 UTC → 北京时间，精确到毫秒 `yyyy-MM-dd HH:mm:ss.SSS`
- 卡片 padding / 头像 / 字号 / 行距整体再收紧，值单行省略

### 5. 节点页按图4/图5 重做，全部真实数据
- 顶部 2x2 统计 + 两流量卡，数字来自官方字段聚合：
  节点总数（`/node` 条数）、已检测在线（`/nodeinfo` 回填）、我的隧道（`/tunnel` 条数）、
  当前连接（`cur_conns` 求和）、今日入/出站（`today_traffic_in/out` 求和）
- 搜索框 / 仅在线 / 未过载 自绘复选框 / 简略·详细 分段，全部真过滤真切换
- 节点卡只显示 `/node` 真实 9 字段：`id / name / area / nodegroup / china / web / udp / fangyu / notes`；
  支持协议由 `web`、`udp` 真实值推导；**不写「部分指标」、不编 42 条**
- 「详细」模式逐个向官方 `/nodeinfo` 取 `state / bandwidth_usage_percent / load1 /
  num_cores / version / realIp / total_traffic_out / uptime_seconds`（最多 12 个、60s 节流，
  非会员看不了 VIP 节点就跳过），回填后才画负载条与额外行
- 负载/流量/时长只在官方真给到时显示，取不到整行不画

### 保留不动
五页真分页、悬浮 Dock、OAuth 登录、QQ 原生跳转、检查更新、
按 `[段名]` 隔离本机运行状态、点哪条只拉哪条 `tunnel_config`、
Manifest 组件/权限、资源图标、内核二进制、签名证书。

### 边界
按源码链路 + 真机截图定位修改，**未做联网真机回归**。
`/nodeinfo` 需 token + 节点名，非会员 token 看不到 VIP 节点详情；
官方无「在线用户 / 全局在线隧道」公开接口，统计卡改用本机账号真实聚合字段，不编。

版本 3.6.16（versionCode 40）。
