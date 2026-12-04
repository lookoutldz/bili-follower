# 应用窗口改用 JCEF 设计文档

日期：2026-12-04
状态：草案，待确认

取代 `2026-12-03-desktop-window-design.md` 中「界面载体」的选择（JavaFX WebView → JCEF）。该文档的目标、非目标、反目标和行为设计（5.1–5.5）继续有效，本文只写变化的部分；没提到的行为保持原设计。

## 1. 背景与目的

安装包已经用 JavaFX WebView 显示应用窗口，但 JavaFX 自带的 WebKit 渲染这个 Vue 页面时，局部重绘会画错位置：

- Windows 上「获取最近视频」弹窗在鼠标悬停时变透明（黑白主题都一样）；
- macOS 上同样出现：弹窗里悬停的选项和按钮显示成背后页面的内容，整理页的卡片网格从第二行起整行缺失、只剩一部分，或缩成半尺寸画在别处。

排查结果（2026-12-04）：

- JavaFX 25.0.5.1 与 27.0.1.1 都能复现；GPU 管线（es2）与软件管线（sw）都能复现；关闭 HiDPI 只是减轻；
- 关掉 `backdrop-filter`、改用 `transform` 居中都不能解决；
- 复现结果随图片加载等时序变化，不是某一条 CSS 引起的，前端绕不过去。

结论：换掉 WebView 内核。用户选择 JCEF（Chromium Embedded Framework 的 Java 绑定），渲染与 Chrome 一致。

另外排查到：用户在 macOS 上遇到的「打开时闪退」不是窗口问题，而是 8080 端口被一个旧进程占用，应用启动失败后没有任何提示就退出。这是另一个问题，不在本文范围内（见第 7 节）。

## 2. 目标、非目标、反目标

**目标**
- 安装包启动后，在 JCEF 窗口里显示现有前端页面，渲染效果与在 Chrome 里打开一致。悬停、弹窗、滚动卡片网格时不出现错位或透明。
- 原设计的窗口行为全部保留：关窗口即退出，有任务时先确认；重复启动时切回已有窗口；外部链接交给系统浏览器；窗口模式下导出用系统「另存为」对话框；窗口起不来时退回浏览器。
- 三个平台（macOS、Windows、Linux）的安装包都使用窗口。
- 从代码、构建、CI 和文档中去掉 JavaFX。

**非目标**
- 不改 `java -jar` 和开发模式：它们继续用浏览器。
- 不做托盘，不做后台常驻，不记忆窗口位置。
- 不改前端的页面设计。
- 不处理端口被占用时启动失败的提示（第 7 节）。

**反目标**（技术上能跑，但这样就算失败）
- 运行时从网络下载 Chromium（jcefmaven 的默认行为）。安装包必须自带内核，离线也能打开窗口；找不到内核时退回浏览器，不下载。
- 单个 jar 变成与平台相关，或因为带上某个平台的 Chromium 而显著变大。
- 引入 Maven Central 和现有 JDK 下载源之外的新下载源。
- 原设计的反目标照旧：窗口跳到外部页面回不来、关窗口后进程残留、有任务时一点关闭就直接退出、`java -jar` 或开发模式依赖窗口组件。

## 3. 约束

- 打包流程不变：固定的 Temurin JDK（`packagingJdkVersion`）→ `jlinkRuntime` → `jpackageImage` / `jpackageInstaller`，CI 三平台矩阵，`scripts/smoke-test.sh` 冒烟测试。
- JCEF 来自 Maven Central 上的 jcefmaven：`me.friwi:jcefmaven`（当前 152.0.6），以及各平台的内核 `me.friwi:jcef-natives-<os>-<arch>`（如 `jcef-natives-macosx-arm64`、`jcef-natives-windows-amd64`、`jcef-natives-linux-amd64`）。每个平台的内核约 100 MB。
- jcefmaven 在 macOS 上要求 JVM 参数 `--add-opens java.desktop/sun.awt=ALL-UNNAMED --add-opens java.desktop/sun.lwawt=ALL-UNNAMED --add-opens java.desktop/sun.lwawt.macosx=ALL-UNNAMED`，并要求通过 `CefAppBuilder.setAppHandler(...)` 而不是 `CefApp.addAppHandler(...)` 设置处理器。
- JCEF 的窗口基于 AWT/Swing，而 Spring Boot 默认以 headless 方式运行，`java.awt.headless=true` 时无法创建窗口。
- Linux CI runner 没有图形环境，冒烟测试用 `--bili-follower.ui=none`。
- 破坏性变更：前端、后端、数据库都允许，现有数据可以丢弃（项目声明）。

## 4. 方案

**界面载体**（用户选择）
1. **JCEF ← 选定**：渲染与 Chrome 一致，并且在 Maven Central 上；JavaFX 窗口的所有行为都能对应过来。代价：每个平台的安装包大约增加 100–150 MB（去掉 JavaFX 能省回一部分），窗口改用 Swing，安装包不能再以 headless 方式运行。
2. 系统 WebView（WebView2 / WKWebView / WebKitGTK）：体积小，但 Java 绑定只发布在 JitPack 上（会新增下载源），要么只能自己写本地绑定，工作量大。
3. Chrome/Edge 的 `--app` 模式：不增加安装包体积，但 macOS 上依赖用户装了 Chrome/Edge，关窗口的确认只能用浏览器自带的「离开页面」提示。

**Chromium 内核怎么进安装包**（实现者决定，理由：反目标不允许运行时下载）
- 打包时由 Gradle 从 Maven Central 解析当前平台的 `jcef-natives-*`，把内核放进 app image（例如 `$APPDIR/jcef/`）。运行时 `CefAppBuilder` 指向这个目录，并且关掉下载。
- 内核只进安装包，不进单个 jar。JCEF 的 Java 类（`jcef-api` 等）是否进 boot jar 由实现者决定，前提是 `java -jar` 不会加载它们，jar 也不会明显变大。

## 5. 已确定的设计

### 5.1 何时用窗口

- `bili-follower.ui` 的取值和含义不变（`auto` / `window` / `browser` / `none`）。
- 判断「窗口可用」的条件，从「启动层里有 `javafx.web` 模块」改成「找得到安装包自带的 JCEF 内核目录」：安装包通过 jpackage 的 `--java-options` 传入这个目录（例如系统属性 `bili-follower.jcef-dir=$APPDIR/jcef`），目录存在且内核完整才算可用。`java -jar` 和 `bootRun` 没有这个属性，`auto` 自然用浏览器。（实现者决定，具体属性名和完整性判断由实现决定）
- 退回浏览器的规则不变：`window` 但内核不可用，或者 JCEF 初始化失败（缺系统库、没有图形环境等），都记录警告后用浏览器打开。
- 所有引用 JCEF 或 Swing 窗口的类，只在确认内核可用后才加载（与现在 `JavaFxWindow` 的做法相同）。

### 5.2 窗口（替换 `JavaFxWindow`）

- 新的 `Ui` 实现使用 JCEF 窗口模式（非离屏渲染），由 Swing `JFrame` 承载浏览器组件。标题、图标、初始大小和最小尺寸沿用现有的 `fitWindowSize` 与图标资源。
- 安装包的 JVM 参数设 `java.awt.headless=false`，只在安装包里这样设，`java -jar` 不受影响。macOS 另外加上第 3 节列出的三个 `--add-opens`。
- 页面数据（localStorage 等）放在数据目录下，例如 `<data-dir>/jcef/`，作为 CEF 的缓存目录。旧的 `<data-dir>/webview/` 不再使用，也不迁移（现有数据允许丢弃）。主题等设置会恢复默认一次。
- 关闭：窗口的关闭事件和 macOS 的 Cmd+Q（AWT `Desktop` 的退出处理）都交给现有的 `CloseGuard`。确认框用 Swing 对话框，文案不变（「有任务正在运行。退出后任务会暂停，下次打开应用时继续。」，按钮「退出」「取消」）。确认退出后立即隐藏窗口。
- `close()` 的约定不变：结束 CEF 时不等待，CEF 卡住或从未启动都不能拖住应用退出，进程不能残留。
- `show()`：窗口最小化时先恢复，再调到最前。Windows 上做不到抢焦点时，任务栏按钮闪烁也可以接受（与原设计相同）。

### 5.3 外部链接

- 规则不变：窗口里只显示 `LocalPagePolicy` 判定为本地的页面。其他地址的普通导航、`target="_blank"` 和 `window.open` 都取消，改由系统浏览器打开（复用 `UrlLauncher`）。
- 实现上用 CEF 的导航拦截（`CefRequestHandler.onBeforeBrowse`）和弹窗拦截（`CefLifeSpanHandler.onBeforePopup`），不再需要 JavaFX 那套「先加载、再跳回」的办法。

### 5.4 文件导出与导入

- 导出保持 `export:save` 接口：窗口模式下由后端弹出系统「另存为」对话框，`Ui.chooseSaveFile` 改用 Swing/AWT 实现。（实现者决定：用 AWT `FileDialog` 还是 `JFileChooser`，倾向在 macOS 上更像原生的 `FileDialog`）
- 导入（`<input type="file">`）：实现时先确认 CEF 窗口能正常弹出文件选择框并读取文件；不能的话，用与导出相同的办法由后端弹出「打开」对话框。

### 5.5 打包

- 去掉 JavaFX：`libs.versions.toml` 里的 JavaFX 条目、`javafx` 配置及其 classifier 逻辑、`jlinkRuntime` 的 `modulePath` / `javafx.web` 模块、jpackage 参数里的 `javafx.*` 本地访问项。
- 在 `libs.versions.toml` 中固定 jcefmaven 版本，并固定与之配套的各平台内核版本。Gradle 按当前系统解析对应的 `jcef-natives-*`（macOS arm64/x64、Windows amd64、Linux amd64，与 CI 矩阵一致）。
- jlink：确保运行时包含 JCEF/Swing 需要的 JDK 模块（`java.desktop` 等）。jdeps 推算不到的模块加到 `extraModules`。
- macOS：app image 里带着 CEF 的 framework 和 helper 应用，必须保证 jpackage 生成的 `.app` 在 Apple Silicon 上能启动（代码签名，至少是 ad-hoc 签名，不能因为嵌套的 helper 签名不一致被系统拒绝）。这是最大的风险，实现计划第一步就用一个最小的打包验证它。
  - 「能启动」的标准：从 CI 产物下载 dmg（带 quarantine 属性），安装后只经过与现在相同的一次「仍要打开」，窗口能显示页面，CEF 的 helper 进程（渲染、GPU 等）正常运行。本地构建的 `.app` 能跑不算通过。（实现者决定）
  - 验证不通过时（用户决定）：macOS 仍然使用窗口，与其他平台一致，不改为退回浏览器，也不引入 Developer ID 签名。README 的 macOS 安装说明写明安装后执行一次 `sudo xattr -cr /Applications/BiliFollower.app`（如果确实需要，再补上 ad-hoc 重新签名的命令），之后窗口应能正常显示。此时「能启动」的标准改为：从 CI 下载的 dmg 安装后，执行 README 写明的命令，窗口能显示页面，helper 进程正常运行。
- 只做窗口模式（非离屏渲染），不准备离屏渲染这条备用路径。某个平台上窗口模式起不来时，按 5.1 的规则退回浏览器，并在实现报告中写明是哪个平台、原因是什么。（实现者决定，理由：离屏渲染要多引入 JOGL 并维护第二套代码，而退回浏览器的路径本来就有）
- Linux：deb 的 `--linux-package-deps` 改成 CEF 需要的系统库（NSS、ATK、GBM、xkbcommon、ALSA 等，具体列表由实现时按 CEF 文档和干净系统上的验证确定）。原来给 JavaFX 列的库去掉不需要的。
  - 支持的发行版：Ubuntu 22.04 及以上、Debian 12 及以上。64 位 time_t 改名前后包名不同的库（如 `libasound2t64 | libasound2`），用 deb 依赖的「或」写法同时写上两个名字。手动验证至少覆盖干净的 Ubuntu 24.04 和 Debian 12。（实现者决定）
- Windows：msi 和免安装 zip 都带上内核。

### 5.6 冒烟测试与 CI

- `scripts/smoke-test.sh` 仍用 `--bili-follower.ui=none`。原来「运行时包含 `javafx.web` 模块」的检查改为「app image 里有完整的 JCEF 内核目录」。
- 新增一项窗口启动检查，只在有桌面会话的 macOS 和 Windows runner 上运行：用 `--bili-follower.ui=window` 启动打包好的程序，确认日志里窗口启动成功、没有退回浏览器，然后通过 `app:quit` 退出，并确认进程没有残留。Linux runner 没有图形环境，不跑这一项（不为它引入 Xvfb），靠手动验证。（实现者决定，理由：只检查目录的话，CEF 起不来的安装包也会通过 CI，到了用户那里才悄悄退回浏览器）
- CI 不新增下载步骤，内核只经 Gradle 从 Maven Central 获取。

### 5.7 文档

- README：去掉 `~/.openjfx/cache` 和 JavaFX 的说明，改成安装包内含 Chromium 内核（JCEF），并写明体积。macOS 如需 `xattr` 命令（见 5.5），写在安装说明里。`bili-follower.ui` 的 `auto` 说明改为「安装包自带窗口组件时显示应用窗口」。
- 原设计文档 `2026-12-03-desktop-window-design.md` 的状态改为「界面载体已由 2026-12-04-jcef-window-design.md 取代」。

## 6. 留给实现者决定

- JCEF 初始化与 Swing 线程（EDT）的配合，以及与 Spring 启动线程的同步方式（沿用现在「启动超时就退回浏览器」的思路）。
- 内核目录的具体位置、属性名、完整性判断，以及 `CefAppBuilder` 关闭下载的具体做法（如 jcefmaven 的安装标记文件）。
- CEF 的命令行开关（如关闭 GPU 相关功能以提高稳定性），只在验证中确实需要时才加。
- 测试的拆分：界面模式判定（改成依赖「内核目录是否可用」）、导航是否放行、关闭时是否确认，应能脱离 JCEF 单测。涉及 JCEF 的部分靠冒烟测试和手动验证。手动验证必须覆盖这次的 bug：在 macOS 和 Windows 上打开「获取最近视频」弹窗并悬停各个选项，在整理页滚动卡片网格。

## 7. 不在本文范围

- 端口被占用时安装包没有提示就退出（这次用户在 macOS 上遇到的「闪退」）。另行处理，见 `2026-12-04-port-in-use-design.md`。