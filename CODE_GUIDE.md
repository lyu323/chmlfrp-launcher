# ChmlFrp 启动器 · 新手读码指南

> 同步统一隧道启动器 v4.0.7 的「新手注释层」。目标：没写过 Android 的人
> 也能在 20 分钟内找到想改的地方并安全改掉。

## 0. 先记住一句话

**这是一个纯 Java、界面全靠代码 `new` 出来的 App。**
没有 XML 布局、没有 Gradle、没有 Kotlin。所有页面都是：

```java
LinearLayout box = Ui.card(this);
box.addView(Ui.button(this, "按钮文字", 1, v -> 干点什么()));
```

弹窗统一用 `new GlassDialog.Builder(this).setTitle(...).setView(...).show()`，
不用自己碰 `AlertDialog`。

## 1. 目录地图

| 路径 | 是什么 |
| --- | --- |
| `src/.../AppInfo.java` | **版本号唯一来源** + 能力清单 + 自检报告 |
| `src/.../MainActivity.java` | 四页 UI 与全部按钮回调（最大，但套路统一） |
| `src/.../*Service.java` | 前台服务，真正跑 `libfrpc.so` 的地方 |
| `src/.../UpdateChecker.java` | 检查 GitHub Releases 新版本 |
| `src/.../Ui.java` | 自绘组件 + 主题色板 |
| `src/.../GlassDialog.java` | 液态玻璃弹窗 |
| `AndroidManifest.xml` | 包名、权限、版本、入口 |
| `build.sh` | 一行命令构建 + 签名 |
| `package-info.java` | 包级说明书（IDE 打开包时自动显示） |

## 2. 改版本号的清单（4 处，缺一就会显示错）

1. `AppInfo.VERSION` / `VERSION_CODE`
2. `UpdateChecker.APP_VERSION`（我们已改成直接引用 `AppInfo.VERSION`）
3. `AndroidManifest.xml` 的 `versionName` / `versionCode`
4. `build.sh` 的 `--version-name` / `--version-code`

> 历史坑：Cpolar 仓库 Manifest 是 1.4.0，UpdateChecker 还写着 1.3.0，
> 用户看到两个版本号。v4.0.7 同步时已修成单一来源。

## 3. 一次启动发生了什么

```
点图标 → MainActivity.onCreate()
  ├─ 装崩溃捕获 / 读配置与主题
  ├─ 用 Ui.* 搭出四页界面
  ├─ 3D 启动层（可跳过）→ 播完自己移除
  ├─ 免责声明（首次）→ 同意后才进主界面
  └─ 启动后延迟自动检查一次更新（可关）
```

**别踩的坑**：全屏覆盖层必须写「结束回调移除自己 + 超时看门狗」两道保险。
统一壳曾因为只隐藏内部舞台、没移除黑色父容器，导致点完同意全屏黑屏（不闪退）。

## 4. 内核为什么不能省

`libfrpc.so` 是**可执行 ELF**，不是 JNI 库。启动隧道时用 `ProcessBuilder`
跑 `nativeLibraryDir` 里的真实文件路径，所以 Manifest 必须写
`extractNativeLibs="true"`，系统安装时会解压一份出来。
应用私有目录在 targetSdk 29+ 禁止执行二进制（W^X），
`extractNativeLibs="false"` 只对 `System.loadLibrary` 有效。
**安装后比下载包大是系统行为，清缓存清不掉。**

## 5. 这次同步更新了什么（v3.3.1）

- 新增 `AppInfo`：版本单一来源 + 能力清单 + 运行时版本自检
- 设置页加「🔍 版本自检」：自动识别模块版本、系统已装版本、ABI、内核架构
- 修版本不一致：UpdateChecker 改为读 `AppInfo.VERSION`
- `package-info.java` + `CODE_GUIDE.md` + 源码「【新手导读】」注释
- 与统一隧道启动器 v4.0.7 的能力清单 / 自检逻辑保持一致

## 6. 我改坏了怎么办

- 编译报错：`javac -bootclasspath android.jar -d /tmp/classes $(find src -name '*.java')`
- 界面黑屏 / 点不动：搜 `MATCH_PARENT` 的 overlay，检查有没有 `removeView` 兜底
- 版本号对不上：打开 App 点「🔍 版本自检」，它会把代码版本和系统已装版本并排显示

*改了架构记得顺手更新这份指南。*
