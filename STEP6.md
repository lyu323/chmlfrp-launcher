## 第六步：真分页 + 登录后隧道显示 + 启动修复

### 1. 功能放进对应导航栏，切换有效果
上一版 5 个 Tab 只是把一张长滚动页滚到对应卡片。这版改成**5 个真正独立的页面**：
- 隧道：隧道列表 + 启动 / 停止 / 刷新列表
- 节点：配置与运行状态 + 刷新
- 日志：操作记录 + 读取运行日志 + 清空
- 我的：登录状态 + 登录 / 切换账号 + 退出
- 设置：检查更新 + 联系作者 QQ

点 Tab 只显示该页，带 180ms 淡入 + 轻微上移；Dock 选中态同步。
悬浮胶囊 Dock、透字效果、状态栏/手势条安全区全部沿用第五步，没换皮。

### 2. 登录后不显示隧道
- 登录成功（OAuth 或粘贴令牌）、重新打开 App、点刷新 → 后台调官方 `/tunnel`，
  `TunnelStore.parse` 渲染隧道名 / 在线状态 / 节点 / 类型 / 本地端口 / 连接地址；
  同时写本机缓存，离线也能显示
- cpolar 官方没有隧道列表 API，隧道页读本机 `cpolar.yml`，登录保存 authtoken 后立即可见
- 统一壳隧道页分两节：ChmlFrp 官方列表 + Cpolar 本机列表，各自一组启停

### 3. 无法启动
根因：精简后 `Config.names()` 在没有真实文件时仍返回占位 `default`，界面显示
「1 个配置文件」，但服务实际读的 `filesDir/current.conf` 并不存在 ——
`FrpService.runOnce()` 直接判定「配置为空」为致命错误，进程根本起不来。

修复：
- 点「启动」时若 `current.conf` 不存在或为空，自动用当前 token 调官方
  `tunnel_config`（从已拉取的隧道列表取节点名与隧道名）→ 解析多种官方返回形态
  （data 字符串 / data 对象 / state:success / 裸 INI-TOML 文本）→ 写入 `current.conf`
  → 再发启动 Intent；失败弹白卡写清原因，不再只丢一句 toast
- 拉取结果做 `code/state` 校验，错误响应不会被当成配置写进去
- cpolar 启动前若 `cpolar.yml` 为空，用已保存的 authtoken 生成默认配置再启动
- 停止仍走 `startService`（不用前台服务），启动后 1.5s 与每 2s 按真实进程刷新状态
- 登录/OAuth 回调同时把 token 写进 Service 实际读取的 SharedPreferences

### 未改动
AndroidManifest 组件/权限/queries、全部资源与图标、内核二进制、签名证书；
OAuth 授权登录、QQ 原生跳转、检查更新、第五步删掉的两行文案保持现状。
versionName +0.0.1、versionCode +1，同证书可直接覆盖升级。
UI 与业务均为纯 Java，无第三方库、无新增权限。

### 边界
按源码链路定位修复，**未做联网真机回归**：官方 `/tunnel`、`tunnel_config`
的实际返回形态以线上服务为准，解析失败会给出明确原因而不是静默失败。

版本 3.6.11（versionCode 35）。
