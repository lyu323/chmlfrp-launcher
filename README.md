# ChmlFrp 启动器

**v6.10.0 三仓库同步：隧道状态修复 · 自动检测更新 · 入口去重**

- 修「登录后假在线」：官方在线状态与本机进程状态彻底分开，不再用 contains("1") 猜；按钮按本机真实进程显示启动/停止。
- 修「点关闭弹出隧道操作菜单」：配置守卫只在启动时执行，停止直接停，配置为空只给一句明确提示。
- 「自动更新 frpc」改名「自动检测更新」：进入 App 时检测新版本，有就弹「去下载」白卡；6 小时节流。
- 功能中心 5 类从 47 项去重到 29 项，去掉重复自检与纯说明项；设置页主题/版本历史/安装状态重复入口一并去重。
- 纯 Java；三仓库各 1 个整体单包，沿用原签名可直接覆盖升级。

---

# ChmlFrp 启动器

**v6.9.0 三仓库同步：登录修复 · UI 去重 · 精简到基础功能**

- 登录：Keystore 不可用自动降级、迁移不丢登录态、Cpolar 直达粘贴 authtoken、单行账号+隐藏密码输入、失败原因可读、写完回读校验。粘贴令牌为首选。
- UI：删掉与下方大按钮重复的右上「登录」、登录弹窗重复的「取消」、未登录时的破折号资料卡。
- 精简：功能中心 73 项、设置页信息/说明类、用户中心详情类、⋮ 菜单追加项、签到全部移除；只保留登录、隧道、节点、日志、流量、保活、外观、检查更新。
- 纯 Java；三仓库各 1 个整体单包，沿用原签名可直接覆盖升级。

---

# ChmlFrp 启动器

**v6.8.0 三仓库同步：UI 重做 · 信息类迁入设置 · 永久登录简化 · bug 修复**

- UI：弹窗固定标题/底部 + 5 类功能中心；用户中心未登录态改一句说明 + 单按钮；去掉冗余面板入口与破折号墙。
- 设置：新增「设备与关于 / 令牌与签到」，外观主题与通知栏设置归位；功能中心不再列这些。
- 登录：6 个入口收敛成「登录 / 切换账号」一个；切换免指纹，仅查看令牌/删除需锁屏凭据；文案口语化。
- 修复：查看说明误关开关、账号数恒为 0、退出后仍显示已登录、主题 21 套名不副实、58/59 空壳、acctSave 参数、migrate 高频读 SP。
- 纯 Java；三仓库各 1 个整体单包，沿用原签名可直接覆盖升级。

---

# ChmlFrp 启动器

**v6.7.0 三仓库同步：多账号加密档案 + 永久登录更安全 + 功能修复**

- 多账号：账号列表/切换、保存当前、添加（密码登录或粘贴令牌）、重命名、删除；统一壳同时管 ChmlFrp + Cpolar 两套档案。
- 安全：Android Keystore AES-256-GCM 加密令牌，SP 无明文；首次启动迁移旧明文即删；切换/删除/查看完整令牌需系统锁屏凭据；密码不落盘。
- 修复：功能中心 idAt 错位、多账号切换写读不一致、官方参数启动与主题假开关、签到端点诚实说明、Cpolar 明文令牌。
- UI：白卡细描边、分割线内缩、统一按压反馈、弹窗 180ms 入场。
- 纯 Java 实现；三仓库各 1 个整体单包，沿用原签名可直接覆盖升级。

---

# ChmlFrp 启动器

**v6.6.0 三仓库同步：官方文档登录 + 真实详情 + 外观中心 + 精简无用入口**

- 按 docs.chmlfrp.net/API/v2 与 www.cpolar.com/docs 重做：/login 账号密码永久登录、/userinfo 17 字段、/tunnel 19 字段、/node + /nodeinfo、/qdxx.php；cpolar authtoken + cpolar.yml + 9200/4040。
- 纠正上一版误判：邮箱 / 带宽 / 注册时间等字段官方 /userinfo 确实有，已接回真实值。
- 从功能中心与菜单移除 21 项无用 / 重复 / 装饰入口，实现类保留不删。
- 外观中心：8 套主题 + 4 项自定义 HEX 配色 + 本机背景图；弹窗 200ms 缩放淡入。
- 纯 Java 实现（UI 代码绘制），Python 仅用于生成 / 构建脚本；三仓库各 1 个整体单包。

沿用原签名，直接覆盖升级。

---

# ChmlFrp 启动器

**v6.5.0 三仓库同步（批次 3.13.0）：闪退修复 + UI 精细化 + 全架构单包**

- 修启动/关闭隧道闪退：STOP 误用 `startForegroundService` 触发 Android 8+ 5 秒契约崩溃；已按动作分流并给四个 Service 补兜底。
- 用户组不再被长状态文本撑爆；0 值流量条不再画满格；数值不再折行。
- 按 ME Frp 官方启动器架构重组设置页/用户中心分组，新增真生效的主题模式与 8 个强调色；色板降饱和、圆角与字号收敛。
- `FeatureHub` 73 项历史功能全部保留，新增分组只是重组入口。
- 三仓库各仅 1 个整体包，统一壳与 chm 均含 arm64/armeabi-v7a/x86_64，cpo 本版补齐三 ABI。

沿用原签名，直接覆盖升级。

---

# ChmlFrp 启动器

**v6.4.0 三仓库同步（批次 3.12.0）：历史功能全量回归 + UI 收紧**

- 新增自包含 `FeatureHub`，把历史完整版 73 项功能以新白卡全部接回：自检 / 内核体检 / 批量启动 / 连接地址 / 备份恢复 / 节点测速 / 日志搜索与诊断 / 设备与架构 / 主题 / 通知栏 / 内置小站 / 站点模板 / 代码片段等。顶栏盾牌即「功能中心」。
- 模板弹窗改两行紧凑列表，**INI 4 + TOML 4 共 8 套**，字号收敛、取消右下、白卡统一限高。
- 节点空态加「去登录 / 刷新」按钮，筛选与简略·详真生效；日志 tag 分级配色、过滤工具全接回。
- 启动前配置非空校验，不再空跑守护报「配置为空」。
- v6.3.0 的双引擎账号、真保活锁、真预检 / 测速 / 通知字段、自动更新、单包合并全部保留。

五页框架与白色胶囊 Dock 不变。沿用原签名，直接覆盖升级。

---

# ChmlFrp 启动器

**v6.3.0 三仓库同步（全面排查修复）**

### 修掉的硬 bug
- **一停止隧道就闪退**：`startForegroundService` 发 `ACTION_STOP`，而 Service 的 STOP 分支不调 `startForeground()`，Android 直接抛 `RemoteServiceException` 杀进程。STOP 一律改普通 `startService`。
- **一打开就显示已启动**：启动时无条件自动拉服务 + 把面板 `online` 字段当本机运行态。现在只有「上次确实启动过且恢复开关打开」才恢复；运行态只读 `wantRunning` / `wantTunnel`。

### 功能回归与双引擎
- 统一壳真能登两个引擎：ChmlFrp OAuth / Cpolar 面板、按引擎粘贴 Token、双引擎账号合并切换、分别退出、分别打开面板；Cpolar 本机 4040 状态无 Token 也读。
- 通知栏字段设置不再是空弹窗，真实多选写回 `notifyFields` 掩码。
- 隧道卡补连接地址（API 字段 + 本地配置端点兜底），没有就明确写「未取得」。
- 启动静默刷新不再弹「正在刷新…」；菜单项全保留。

### UI 修正
菜单改圆角白卡 + 列表滚动 + 底部固定取消 + 高度上限 78% 屏（不再撑满全屏、取消不再被挤掉）；设置页符号图标全换成自绘线性图标；页面底部留白加大，开关不再被 Dock 压住；五页框架与白色胶囊 Dock 不变。

### 包型（按你要求合并）
- 统一隧道：**1 个**（6.3.0，内含 arm64-v8a / armeabi-v7a / x86_64 全 ABI）
- ChmlFrp：**1 个**（3.11.0，全架构）
- Cpolar：**1 个**（2.2.0）

三个包名互不相同可并存，沿用原证书直接覆盖升级，配置不丢。

---

# ChmlFrp 启动器

**v6.2.0 三仓库同步（功能全量回归 + UI 修正）**

去仓库翻了 v5.1.0 及更早历史源码，把真跑的逻辑逐条接回五页 UI 框架：

- 官方 v2 `/tunnel` 拉真实隧道列表、`/userinfo` 拉真实账号、`/tunnel_config` 拉合并配置
- OAuth2 PKCE 登录 / 粘贴 Token / 多账号档案 / 退出登录 / 自动续期
- `Sign` 真实签到状态查询（v1 域名未公开则明确标注未取得，不假造接口）
- Cpolar 侧读本机 4040 接口与官方面板
- 流量改为按自然日真实累计（`DailyUsage`），不再把速度采样当每天字节数

**删掉全部写死假值**：3013884522@qq.c…、27.00 GB、注册时间、在线用户 1769、未登录却显示已签到、参考图示例节点。没有数据源的字段统一显示「—」，用户卡 8 格改挂 `/userinfo` 真实字段（用户名 / 用户 ID / 用户组 / 积分 / 隧道数量 / 当前连接 / 累计上行 / 累计下行）。

**UI**：头像改圆形首字、所有弹窗统一圆角白卡、签到按钮三态（登录 / 去签到 / 已签到）、统计卡改「本机账号」等真实口径、页面底部留白避免被 Dock 截断、7 天趋势补齐。

五页框架与白色胶囊 Dock 不变：隧道管理 / 节点监控 / 运行日志 / 用户中心 / 设置。

---

# ChmlFrp 启动器

**v6.1.0 三仓库同步**：UI 沿用参考图五页框架（1:1），把 v5.1.0 的真实功能全部接回——配置编辑/新建/导入/导出/转换、Token 登录与多账号、隧道启停走真实 Service、节点聚合与测速、runtime.log 读取复制清空分享、真实流量统计、保活开关写回原有 SharedPreferences、内核探测与更新检查、权限体检。

五个页面框架不变：隧道管理 / 节点监控 / 运行日志 / 用户中心 / 设置 + 白色胶囊 Dock。
本版修掉：状态栏压住顶栏、底栏字形不统一、停止按钮仍显示 ▶、缺连接地址、⋮ 无菜单。

---

# ChmlFrp 启动器

**v6.0.0 三仓库同步重构（已被 v6.1.0 取代）**：界面按参考图 1:1 重做为五个页面，非参考图内的面板、特效、皮肤、创意工具全部删除。

页面：隧道管理 / 节点监控 / 运行日志 / 用户中心 / 设置，底部五 Tab 胶囊 dock。
保留：隧道启停、节点与统计、运行日志复制、账号信息、流量趋势、守护进程与保活开关、内核管理。

---

# ChmlFrp 启动器

**v5.1.0 三仓库同步发版**：`unified-launcher` / `chmlfrp-launcher` / `cpolar-launcher` 三个仓库同时更新、同时出包。

界面统一为系统原生浅色：白底大卡片、加大字号、加深文字、足留白、细线按钮、干净底栏。业务功能一个没删。

版本：统一壳 5.1.0 · ChmlFrp 3.7.0 · Cpolar 1.8.0。签名沿用原证书，可直接覆盖升级。

---

# ChmlFrp 启动器 · Android 端 frpc 启动器

第三方本地启动器：只在手机本地运行 `frpc` 内核，配合 ChmlFrp 官方面板使用。
**本仓库不提供任何服务器、节点或隧道服务**，节点可用性、带宽、账号与签到规则均由官方决定。

> 非官方项目，与 ChmlFrp 官方无隶属关系。采用 [MIT](LICENSE) 许可。

**包名 `net.lyu323.chmlfrp` 保持不变**：v3.3.2 可**直接覆盖安装 v3.2.0**，令牌、配置、主题与隧道缓存全部保留。

## 下载

[Releases](https://github.com/lyu323/chmlfrp-launcher/releases) · 当前版本 **v3.3.2**

| 文件 | 适用 |
| --- | --- |
| `ChmlFrpLauncher-v3.3.2-arm64.apk` | 推荐，绝大多数现代安卓手机（arm64-v8a） |
| `ChmlFrpLauncher-v3.3.2-allarch.apk` | arm64 / armeabi-v7a / x86_64 |
| `ChmlFrpLauncher-v3.3.2-source.zip` | 与本仓库一致的源码快照（MIT，零二进制、零密钥） |

两个架构 APK 内置同一套检查更新，都连接本仓库 Releases；同一签名证书，可互相覆盖安装。

## 检查更新 · 本地下载 · 更新日志（v3.3.2）

**启动后自动检查一次**：App 启动几秒后访问本仓库公开接口
`https://api.github.com/repos/lyu323/chmlfrp-launcher/releases/latest`：

- **有新版本才弹窗**，没有就完全静默（不 Toast、不打扰）；
- **不是强制更新**：同一版本只提醒一次，6 小时内重复启动不重复联网；
- **设置里可关闭**「启动后自动检查更新」，关掉后只有手动点「检查更新」才联网；
- 手动检查带 **10 分钟本机缓存**，可「↻ 强制刷新」忽略缓存；
- 只 GET 版本信息（tag / 标题 / 更新说明 / 下载直链），**不上传**任何设备、账号、令牌 / authtoken 或日志；不带任何令牌。

**App 内本地下载（不跳浏览器）**：更新弹窗点「⬇ 本地下载」→ 直接从 GitHub Release 资产把 APK 下载到 App 私有目录（带进度条），完成后**调起系统安装界面，是否安装由你确认**。不自动下载、不静默安装、不绕过系统签名校验；下载地址只接受 `github.com` 及其资产 CDN，重定向后的域名仍会再校验一次，并校验文件长度与 ZIP 魔数。下载失败可回退「打开 Releases 下载页」或「复制下载直链」。

**更新日志**：弹窗里的 Release 说明会自动整理成好读的文字（去掉 Markdown 标记）；点「查看更新日志」直接打开本仓库 [CHANGELOG.md](https://github.com/lyu323/chmlfrp-launcher/blob/main/CHANGELOG.md) 看每一版更新了什么，也可在关于页 / 设置页进入。


## 3D 动态启动特效（可关闭）

v3.3.2 新增纯 Canvas 手写、零第三方依赖的启动界面：透视投影的旋转线框二十面体（三层描边辉光）、外层反向立方体、三条倾斜光环、60 个环绕粒子、中心光晕、扫描光带、应用名与呼吸进度条，约 2.3 秒后淡出。

**设置 → 版本更新 → 「3D 动态启动特效」可关闭**，关闭后启动更快、更省电；特效加载失败也不影响主流程。

> 免责声明版本已升级，**首次打开本版会重新弹一次**免责声明，点同意即可（本机配置不受影响）。


## 同账号下的两个项目

| 仓库 | 地址 | 说明 |
| --- | --- | --- |
| `chmlfrp-launcher` | https://github.com/lyu323/chmlfrp-launcher | 本项目（检查更新 / 本地下载连接这里） |
| `cpolar-launcher` | https://github.com/lyu323/cpolar-launcher | 同账号下的另一个项目（Cpolar 启动器，连接它自己的 Releases） |

两个项目各自独立维护、各自开源、包名不同（签名证书相同，可同时安装、互不覆盖），都带检查更新与本地下载，但**各连各的仓库**，不互相混用。

## 主要能力

- 官方 OAuth 登录 / 粘贴令牌直登 / 多账号本机档案
- 隧道列表多选、一次启动多条、配置拉取与 INI 编辑
- 前台服务守护与网络恢复重连、通知栏启停重启、通知字段自定义
- 节点连通预检、内核能力与配置格式兼容检查、连接诊断
- 签到中心、设备与 ROM 适配说明、21 套主题、液态玻璃弹窗、隐藏后台
- 日志搜索 / 只看异常 / 脱敏分享 / 一键自检
- 「联系作者」直达 QQ 官方加好友页（`mqqopensdkapi` 通道，零联网、不写剪贴板）
- 检查更新 / 本地下载 / 项目地址 / Star / 更新日志 / 开源许可

## 开源边界

**公开**：本 App 自己编写的 Java 源码、资源、构建脚本、文档（MIT）。

**不公开 / 不在仓库与源码 zip 中**：
- 签名密钥 `.jks` 与任何硬编码密码 —— `build.sh` 只从 `KS_PASS` / `KEY_PASS` 环境变量读取；
- 第三方 `libfrpc.so` 内核二进制 —— 不属于本仓库代码，请自备后放入 `FRPC_LIBS_DIR`；
- 任何访问令牌、账号密码、设备标识、个人节点地址或私有域名；示例节点一律 `node.example.com` 占位。

`CLIENT_ID` 是官方 OAuth 的公开参数，不是密钥。

## 隐私

配置、令牌 / authtoken、日志、隧道列表只存在本机应用私有目录，不上传任何服务器。
外部连接：官方 API 与节点、`api.github.com`（启动自动检查一次 + 手动检查）、浏览器跳转 `github.com`，以及**仅在你点「本地下载」时**的 GitHub 资产 CDN。
App 内置的「联系作者」是 QQ 官方公开加好友短链（非凭证），点击只拉起 QQ。
无广告 / 统计 / 崩溃上报 / 推送 SDK。下载与安装均需你手动触发和确认。


## 从源码构建

仓库**只含 Java 源码与资源**，不含第三方内核二进制、Android SDK 与签名密钥。

```bash
export JH=/path/to/jdk17
export BT=/path/to/android-build-tools
export AJ=/path/to/android-35/android.jar
export FRPC_LIBS_DIR=/path/to/jniLibs      # 下含 arm64-v8a / armeabi-v7a / x86_64
export OUT_DIR=./out
# 可选签名（不设置则输出未签名 APK，仅供本地调试）
export KS_FILE=/path/to/your.jks KS_PASS='密码' KEY_PASS='密码'
bash build.sh
```

## 反馈与许可

[Issues](https://github.com/lyu323/chmlfrp-launcher/issues) 或 App 内「✉ 联系作者」。[MIT](LICENSE) · 第三方内核二进制不在本许可范围内。

项目主页、下载与反馈入口统一使用 GitHub 地址：https://github.com/lyu323/chmlfrp-launcher


## v3.3.2 · 同步统一启动器 v4.0.7

- 新增 `AppInfo`：版本单一来源 + 能力清单 + 运行时版本自检
- 设置页新增「🔍 版本自检」，自动识别模块版本、系统已装版本、ABI、内核架构
- 修版本不一致：`UpdateChecker.APP_VERSION` 改为读 `AppInfo.VERSION`
- 新增 `package-info.java` / `CODE_GUIDE.md` / 源码「【新手导读】」注释
- 与统一隧道启动器 v4.0.7 的能力清单、自检逻辑保持同步


## 🔗 三仓库互链 · 5 个版本（同一轮发布）

| 分组 | APK | 大小 | 直链 |
| --- | --- | --- | --- |
| 统一 2 版 | `UnifiedLauncher-v4.3.7.apk` 主包 | 12 MB | https://github.com/lyu323/unified-launcher/releases/download/v4.3.7/UnifiedLauncher-v4.3.7.apk |
| 统一 2 版 | `UnifiedLauncher-v4.3.7-allabi.apk` | 30 MB | https://github.com/lyu323/unified-launcher/releases/download/v4.3.7/UnifiedLauncher-v4.3.7-allabi.apk |
| chm 2 版 | `ChmlFrpLauncher-v3.6.7-arm64.apk` | 13 MB | https://github.com/lyu323/chmlfrp-launcher/releases/download/v3.6.7/ChmlFrpLauncher-v3.6.7-arm64.apk |
| chm 2 版 | `ChmlFrpLauncher-v3.6.7-allarch.apk` | 41 MB | https://github.com/lyu323/chmlfrp-launcher/releases/download/v3.6.7/ChmlFrpLauncher-v3.6.7-allarch.apk |
| cpo 1 版 | `CpolarLauncher-v1.7.7.apk` | 34 MB | https://github.com/lyu323/cpolar-launcher/releases/download/v1.7.0/CpolarLauncher-v1.7.7.apk |

- 🏠 [统一隧道启动器 · v4.3.7（2 个 APK）](https://github.com/lyu323/unified-launcher)
- 📦 [ChmlFrp 启动器 · v3.6.7（2 个 APK）](https://github.com/lyu323/chmlfrp-launcher)
- 🌐 [Cpolar 启动器 · v1.7.0（1 个仓库）](https://github.com/lyu323/cpolar-launcher)
- 🗄 [归档 Release（历史 APK + 全部源码）](https://github.com/lyu323/unified-launcher/releases/tag/archive)

三个仓库同一轮同步发版，App 内也有「📦 全版本下载中心 / 相关版本」页可直接打开直链。
主包 / `-allabi` 的唯一区别是多带几份内核，代码、dex、功能、签名、权限完全相同。


---

## 三仓库同步（v5.1.0）

本仓库继续独立发版，界面与主仓库同步。ChmlFrp 与 Cpolar 两套控制台已合并到 **lyu323/unified-launcher**，包名 `net.lyu323.unified`，签名沿用原证书，可直接覆盖升级。

v5.0.0 起界面统一为系统原生浅色样式。本次已同步更新。
