# 安装包使用自带窗口 设计文档

日期：2026-12-03
状态：界面载体已由 2026-12-04-jcef-window-design.md 取代（JavaFX WebView → JCEF），其余行为设计仍有效

## 1. 背景与目的

安装包（`./gradlew packageDist` 产出的 dmg / msi / deb 与免安装包）现在没有窗口：启动后用默认浏览器打开 `http://localhost:<port>/`，进程在后台运行。用户的问题有两个：

- 页面跑在浏览器里，不像一个独立的应用；
- 关掉浏览器标签页后，不知道怎么重新打开（实际上再启动一次应用就会重开页面，但用户看不出来，macOS 上程序也不在 Dock 里显示）。

目标是让安装包像普通桌面程序一样：打开后出现应用自己的窗口，关窗口就是退出，再打开就是重新启动。

## 2. 目标、非目标、反目标

**目标**
- 安装包启动后，在 JavaFX WebView 窗口里显示现有前端页面，不再打开浏览器。
- 关闭窗口即退出程序（走现有的退出流程，等价于「设置 → 程序 → 退出程序」）。有任务在运行时先弹窗确认。
- 程序已在运行时再次启动它，把已有窗口调到最前面，然后第二个进程自行退出。
- 页面里的外部链接（B 站空间页、视频等）用系统默认浏览器打开，窗口本身始终只显示本地页面。
- macOS、Windows、Linux 三个平台的安装包都使用窗口。

**非目标**
- `java -jar bili-follower.jar` 和开发模式（`bootRun` + `pnpm dev`）不使用窗口，保持现在的浏览器行为。单个 jar 保持与平台无关。
- 不做托盘 / 菜单栏图标，不支持「关窗口后留在后台继续跑任务」。
- 不记忆窗口大小和位置。
- 不在 Spring 启动完成前显示启动画面（启动期间与现在一样没有界面反馈）。
- 不改前端的页面设计，只在必要处适配窗口环境。

**反目标**（技术上能跑，但这样就算失败）
- 在窗口里点外部链接后，窗口跳到了 B 站页面、回不来。
- 关窗口后进程仍在后台运行（用户又回到「看不到它、不知道它还开着」的状态）。
- 有任务在跑时一点关闭就直接退出，没有任何提示。
- 为了窗口而让 `java -jar` 或开发模式变得依赖 JavaFX、或者无法启动。
- 打包流程引入 Maven Central 和现有 JDK 下载源之外的新下载源。

## 3. 约束

- 打包使用 `gradle.properties` 中固定的 Temurin JDK（`packagingJdkVersion`，当前 25.0.5.1+2），经 `jlinkRuntime`（jdeps 推算模块 + jlink）生成精简运行时，再由 `jpackageImage` / `jpackageInstaller` 打包；CI 在 `.github/workflows/release.yml` 的三平台矩阵里构建，并用 `scripts/smoke-test.sh` 冒烟测试。
- Spring Boot 以 headless 方式运行（见 `SystemUrlLauncher` 注释）。
- 本地 API 受 `LocalAccessFilter` 保护：Host 必须是 localhost / 127.0.0.1，非 GET 请求必须带 `X-Bili-Follower: 1`，Origin 和 `Sec-Fetch-Site` 必须同源。
- 单实例由 `InstanceLock` 保证：拿不到锁的启动会读取 `instance.url`，打开浏览器后抛出 `AnotherInstanceRunningException` 结束。
- 退出由 `POST /api/app:quit` → `ApplicationShutdown.request()` 完成；运行中的任务在下次启动时续跑。
- Linux CI 的 runner 没有图形环境；冒烟测试目前用 `--bili-follower.open-browser=false` 关闭界面。
- 破坏性变更：前端、后端允许（项目声明）。

## 4. 方案

**界面载体**（用户选择）
1. 浏览器应用模式（`--app=URL`）+ 托盘：改动小，但依赖用户装了 Chromium 系浏览器，本质仍是浏览器。
2. **JavaFX WebView 自带窗口 ← 选定**：真正的应用窗口，三平台一致，内核随应用发布；代价是安装包增大约 60–80MB。
3. 系统 WebView（webview_java）：体积小，但库只在 JitPack 发布、维护停滞，macOS 线程模型和 Linux 依赖都麻烦。
4. JCEF：兼容性最好，但每个平台增大 150MB 以上。

**关闭窗口的行为**（用户选择）
1. **关窗口即退出，有任务在跑时先确认 ← 选定**：与普通程序一致，三平台行为相同，不需要托盘。
2. 关窗口后台继续运行 + 托盘重开：Linux GNOME 默认不显示托盘，macOS Dock 重开在 JavaFX 下难处理，又回到「看不到它」的问题。

**JavaFX 的来源**（用户选择）
1. **Maven Central 上的 OpenJFX 模块 jar ← 选定**：Gradle 按当前系统解析对应平台的 jar，jlink 直接链接进运行时（与 OpenJFX 官方 Maven 插件做法一致）；不新增下载源，固定 JDK 与 CI 不变。副作用：首次启动时 JavaFX 把本地库解压到 `~/.openjfx/cache`。
2. Gluon 官网 jmods：没有缓存目录，但要额外下载、固定版本、校验 SHA。
3. 换成自带 JavaFX 的 JDK 发行版：需要更换固定的 JDK 和 release workflow 的下载校验逻辑。

## 5. 已确定的设计

### 5.1 何时用窗口

- 界面模式由一个配置项决定，替换现有的 `bili-follower.open-browser`：`bili-follower.ui`，取值 `auto`（默认）、`window`、`browser`、`none`。
  - `auto`：运行时能找到 JavaFX（`javafx.web` 模块在启动层中）则用窗口，否则用浏览器。安装包里有 JavaFX，`java -jar` 和 `bootRun` 用的普通 JDK 没有，所以默认行为自然分开。
  - `none`：不打开任何界面（冒烟测试、无图形环境时用）。
  - `window` 在找不到 JavaFX 时，记录警告并退回浏览器。
  - JavaFX 存在但窗口起不来（没有图形环境、Linux 免安装包缺少 GTK/WebKit 系统库、工具包初始化出错等）时，同样记录警告并退回浏览器（即现在的行为）。理由：浏览器页面里仍有「退出程序」，应用可用；直接退出则在这类环境里完全用不了。（实现者决定）
- JavaFX 只作为编译期依赖进入应用代码，不打进 boot jar；所有引用 JavaFX 类的代码只在确认 JavaFX 可用后才加载，`java -jar` 在没有 JavaFX 的 JDK 上必须照常启动。

### 5.2 窗口

- Spring 应用就绪（`ApplicationReadyEvent`）后启动 JavaFX，打开一个窗口加载 `http://localhost:<port>/`。窗口标题 `bili-follower`，带应用图标，初始大小和最小尺寸由实现决定（适配现有页面布局）。
- 关闭窗口（含 macOS 的 Cmd+Q、Windows 的 Alt+F4）时：
  - 没有运行中的任务（`RUNNING` / `COOLDOWN` 等 `isActive` 状态）→ 直接走 `ApplicationShutdown.request()`。
  - 有 → 弹出确认框：「有任务正在运行。退出后任务会暂停，下次打开应用时继续。」按钮「退出」「取消」。取消则窗口保持打开。
- 页面内「设置 → 程序 → 退出程序」照常可用，进程退出时窗口随之关闭。
- `ApplicationShutdown` 导致的退出（无论从哪里发起）都要确保 JavaFX 平台也一并结束，进程不残留。

### 5.3 外部链接

- 窗口内只允许显示本服务自己的页面（`http://localhost:<port>/` 与 `http://127.0.0.1:<port>/` 下的地址）。
- 任何指向其他地址的导航——普通链接、`target="_blank"`（如 `FollowerDrawer.vue` 中的空间页和视频链接）、`window.open`——都取消，改用系统默认浏览器打开该地址（复用现有的 `SystemUrlLauncher` 或 JavaFX 的 `HostServices`，由实现决定）。

### 5.4 重复启动

- 第二次启动拿不到 `InstanceLock` 时，不再自己打开浏览器，而是向 `instance.url` 中记录的运行中实例发 `POST /api/app:show`（带 `X-Bili-Follower: 1`），然后照旧抛出 `AnotherInstanceRunningException` 安静结束。
- 运行中实例收到 `app:show`：窗口模式下把窗口恢复（若最小化）并调到最前；浏览器模式下在自己的进程里打开浏览器（即现在第二次启动的效果）；`none` 模式什么也不做。
- 请求失败（运行中的实例正在退出等）只记录日志，第二个进程照常结束。
- Windows 会阻止后台进程抢焦点，`toFront()` 往往只让任务栏按钮闪烁。先用 JavaFX 自身能做到的办法尽量把窗口调到前面（如短暂置顶再取消）；做不到时，任务栏按钮闪烁可以接受。不为此引入 Windows 专用的本地调用。（实现者决定）

### 5.5 文件导出与导入

- 导出（`SettingsPage.vue` 用 blob + `<a download>`）在 WebView 里不起作用，而且 `blob:` 导航会被 5.3 的规则拦截；把 `/api/export` 交给系统浏览器也不行（缺 `X-Bili-Follower` 头会被拒）。
- 窗口模式下改为弹出系统「另存为」对话框：前端在窗口模式下调用一个新的本地接口（如 `POST /api/export:save`，同样受 `LocalAccessFilter` 保护），由后端在 JavaFX 线程上弹出保存对话框（默认文件名 `bili-follower-yyyyMMdd-HHmm.json`（与现有导出一致））并写入导出内容；用户取消则什么也不做。浏览器模式保持现在的下载方式。不在页面里注入 JS→Java 桥。（实现者决定）
- 前端需要知道自己是否在窗口里：由后端告知（例如在现有的某个启动时请求的应用信息里加一个字段，或新增接口），不靠 User-Agent 猜。
- 导入（`ImportDialog.vue` 的 `<input type="file">`）：实现时先验证 WebView 能否正常弹出文件选择框并读取文件；不能的话，用与导出相同的方式由后端弹出「打开」对话框。

### 5.6 打包

- 在 `libs.versions.toml` 中固定一个 OpenJFX 25.x 版本，从 Maven Central 获取 `javafx-base`、`javafx-graphics`、`javafx-controls`、`javafx-web`（及其依赖的 `javafx-media` 等）当前平台的 jar。
- `jlinkRuntime` 用 `--module-path` 指向这些 jar，并把所需的 JavaFX 模块加入链接；jpackage 的 `--java-options` 补上 JavaFX 在 JDK 25 上需要的本地访问等参数，使启动时不出现相关警告。
- 本地打包和 CI 都只用 Gradle 从 Maven Central 解析这些 jar，不新增下载步骤。
- Linux 的 deb 需要声明 JavaFX WebView 运行所需的系统库依赖（GTK 等），确保装到干净系统上能显示窗口。

### 5.7 冒烟测试与 CI

- `scripts/smoke-test.sh` 改用 `--bili-follower.ui=none`，原有的页面、API、单实例、退出检查保持不变；单实例检查改为确认第二次启动会调用 `app:show` 并自行退出。
- 增加一项检查：打包出的运行时包含 `javafx.web` 模块（例如对运行时执行 `java --list-modules`）。

### 5.8 文档

- README 中安装包的说明改为：打开后显示应用窗口，关窗口即退出；再次打开会切回已有窗口；首次启动会在 `~/.openjfx/cache` 生成缓存。`bili-follower.open-browser` 的说明改为 `bili-follower.ui`。

## 6. 留给实现者决定

- JavaFX 线程的启动方式（`Platform.startup` 等）及与 Spring 线程的协作方式。
- 确认框是 JavaFX 原生对话框还是页面内对话框（倾向原生对话框，页面卡住时也能关）。
- 外部链接拦截的具体机制（`WebEngine` 的 location 监听、popup handler 等）。
- 窗口初始大小、最小尺寸、图标资源的具体格式。
- 测试的拆分：界面模式判定、导航是否放行、关闭时是否需要确认等逻辑应能脱离 JavaFX 运行时单测；涉及 JavaFX 的部分靠冒烟测试与手动验证。
