/**
 * 【新手导读 · 包说明】ChmlFrp 启动器（独立 App 版本）。
 *
 * 这是一套**纯 Java、零第三方依赖、界面全部用代码画**的安卓启动器。
 * 没有 XML 布局、没有 Gradle；{@code Ui.button()} / {@code Ui.card()} /
 * {@code Ui.row()} 就是「组件库」，{@code GlassDialog.Builder} 就是弹窗容器。
 *
 * 最常改的地方：
 * <ul>
 *   <li>{@link AppInfo} —— 版本号、能力清单、自检报告（**改版本先来这里**）</li>
 *   <li>MainActivity —— 四页 UI 与所有按钮回调</li>
 *   <li>*Service —— 前台服务，用 ProcessBuilder 跑 libfrpc.so</li>
 *   <li>UpdateChecker —— 连接 GitHub Releases 检查更新</li>
 *   <li>Ui —— 组件与 21 套主题色板</li>
 * </ul>
 *
 * 构建：见仓库根目录 CODE_GUIDE.md 与 build.sh。
 * 内核是第三方闭源二进制，不随源码分发，构建时从 CPOLAR_LIBS_DIR /
 * 对应目录取 lib/&lt;abi&gt;/。
 */
package net.lyu323.chmlfrp;
