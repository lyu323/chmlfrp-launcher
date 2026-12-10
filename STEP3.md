## 第三步：删除的非核心功能（实现体已清空，类壳保留便于后续加回）

- 诊断/自检/探测：Diagnose、Precheck、EnginePrecheck、SelfTest、HealthScore、
  KernelInspector、KernelCompat、NetProbe、PortProbe、AccessDoctor、
  ConflictAudit、VersionScan、LatencyWorker
- 部署/站点/脚本/内置服务：DeployStore、SiteTemplates、SnippetRunner、
  MiniWebServer、BackendAdvisor
- 备份/统计/崩溃日志/版本花活：BackupStore、UsageStore、CrashLog、
  VersionHistory、ConfigSnapshot、UpdateVariants
- 模板/转换/签到/声明/隐私/信息页/通知栏定制：Templates、Ini2Toml、
  Sign、CpolarSign、Disclaimer、Privacy、AccessTips、DeviceInfo、
  RomInfo、NotifyFields、Extras

## 保留的核心（未动实现）

- 启动器基础：主界面、隧道配置/启停、账号/令牌、前台服务、开机自启、
  通知栏与磁贴、内核调用、日志
- 检查更新：UpdateChecker + ApkDownloader/ApkInstaller/ApkProvider
- 联系作者：QqHelper
- GitHub 仓库：ReleaseLinks / RelatedLinks
- 全部 UI 视觉类与 Manifest 组件一行未动

## 说明

本版本只做减法：非核心功能的方法实现体清空，主类里对应调用改为安全字面量
（不再执行、也不会因空返回值崩溃）。资源、Manifest、内核二进制、
签名证书与上一版逐字节一致。纯 Java，无第三方库。

版本 3.6.8（versionCode 32）。
