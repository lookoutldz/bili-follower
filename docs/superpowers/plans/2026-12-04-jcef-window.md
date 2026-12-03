# 应用窗口改用 JCEF 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 安装包的应用窗口从 JavaFX WebView 换成 JCEF（Chromium），修掉弹窗悬停透明、卡片网格错位等渲染问题，窗口的其余行为保持不变。

**Architecture:** `Ui` / `UiManager` / `CloseGuard` / `LocalPagePolicy` 不依赖界面库，继续沿用。新的 `JcefWindow` 替换 `component/ui/javafx/JavaFxWindow`。「窗口可用」改为看安装包自带的 JCEF 内核目录是否完整（`bili-follower.jcef-dir`）。打包时由 Gradle 从 Maven Central 取当前平台的 `jcef-natives-*`，解压进 app image，运行时跳过安装和下载。

**Tech Stack:** Kotlin、Spring Boot、Swing/AWT、jcefmaven 152.0.6（Chromium 152）、Gradle、jlink/jpackage、GitHub Actions。

**Spec:** `docs/superpowers/specs/2026-12-04-jcef-window-design.md`（在 `docs/superpowers/specs/2026-12-03-desktop-window-design.md` 的基础上修改）

## Global Constraints

- 运行时绝不下载 Chromium：`CefAppBuilder.setSkipInstallation(true)`，并且 `setMirrors(emptyList())`。内核不完整时退回浏览器。
- 内核只进安装包，不进单个 jar。单个 jar 与平台无关；JCEF 的 Java 类可以放进 jar，但要排除 `me.friwi:jogl-all` 和 `me.friwi:gluegen-rt`。
- 不新增下载源：所有依赖只经 Gradle 从 Maven Central 获取。CI 不新增下载步骤。
- `java -jar` 和 `bootRun`（未设 `bili-follower.jcef-dir`）的行为不变：`auto` 时用浏览器。
- 只做窗口模式（非离屏渲染），不准备离屏渲染这条备用路径。
- 确认框文案：「有任务正在运行。退出后任务会暂停，下次打开应用时继续。」，按钮「退出」「取消」，标题「退出 bili-follower」。
- 另存为对话框：标题「导出关注列表」，过滤 `JSON (*.json)` / `*.json`。
- 版本固定：`jcefmaven = "152.0.6"`；内核版本 `jcef-17e805a+cef-152.0.6+g708dc14+chromium-152.0.7977.83`（与 `jcef-api` 版本相同）。
- 内核 classifier：macOS arm64 → `macosx-arm64`，macOS x64 → `macosx-amd64`，Windows x64 → `windows-amd64`，Linux x64 → `linux-amd64`，Linux arm64 → `linux-arm64`。
- 内核完整的判定（与 jcefmaven 的 `CefInstallationChecker` 一致）：目录里有 `build_meta.json` 和 `install.lock`。
- 提交信息：Conventional Commits，中文描述（见 `commit` skill）。
- 支持的 Linux：Ubuntu 22.04+、Debian 12+。

## Review Focus

1. **再次启动应用时窗口已打开**：应把已有窗口调到最前（最小化的先恢复），第二个进程自行退出。→ Task 3 手动验证项，Task 4 的 window-test 检查 `Show requested by another launch`。
2. **从页面点「退出程序」（`app:quit`）时窗口开着**：进程退出，不残留 CEF helper 进程。→ Task 4 的 `scripts/window-test.sh`。
3. **内核目录不完整**（缺 `install.lock`、属性指向不存在的目录、属性未设）：退回浏览器，不尝试下载。→ Task 1 的 `JcefBundleTest`、`UiManagerTest`。
4. **CEF 初始化失败或卡住**（没有图形环境、缺系统库）：在启动超时内退回浏览器，应用不能挂住，退出时也不能被拖住。→ Task 2 的 `JcefWindow.start` 超时，以及 `UiManagerTest` 现有的回退测试；Linux 上缺库的情况手动验证。
5. **窗口里点 `target="_blank"` 的外部链接**（B 站空间页、视频）：用系统浏览器打开，窗口留在原页面。→ Task 3 的 `JcefNavigationTest` 与手动验证。

---

### Task 1: 「窗口可用」改为看 JCEF 内核目录

**Files:**
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/JcefBundle.kt`
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/config/AppProperties.kt`
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/UiMode.kt`
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/UiManager.kt`
- Test: `src/test/kotlin/io/github/lookoutldz/bilifollower/component/ui/JcefBundleTest.kt`
- Test: `src/test/kotlin/io/github/lookoutldz/bilifollower/component/ui/UiManagerTest.kt`

**Interfaces:**
- Produces:
  - `AppProperties.jcefDir: Path?`（属性 `bili-follower.jcef-dir`，默认 `null`）
  - `object JcefBundle { fun isComplete(dir: Path?): Boolean }`
  - `fun resolveUiKind(mode: UiMode, windowAvailable: Boolean): UiKind`（参数从 `javafxAvailable` 改名）
  - `UiManager` 的内部构造参数 `javafxAvailable` 改名为 `windowAvailable: () -> Boolean`。`@Autowired` 构造器传 `{ JcefBundle.isComplete(properties.jcefDir) }`。窗口工厂在本任务中暂时仍是 `JavaFxWindow`，Task 2 替换。
  - 窗口启动成功时 `UiManager` 打一条 INFO 日志，内容固定为 `App window opened`（Task 4 的 CI 检查依赖这句）。
  - `ui=window` 但内核不可用时的警告改为：`bili-follower.ui=window, but this runtime has no complete JCEF bundle; opening the browser instead`

- [ ] **Step 1: 写失败的测试**

`JcefBundleTest`（用 `@TempDir`）：
- `completeWhenMetaAndLockExist`：目录里建 `build_meta.json`、`install.lock` → `assertTrue(JcefBundle.isComplete(dir))`
- `incompleteWithoutLock`：只有 `build_meta.json` → `assertFalse`
- `incompleteWithoutMeta`：只有 `install.lock` → `assertFalse`
- `incompleteWhenUnsetOrMissing`：`isComplete(null)` 和 `isComplete(dir.resolve("nope"))` 都是 `false`

`UiManagerTest`：
- 把 `javafx` 参数改名为 `windowAvailable`，`resolvesEveryMode` 改用新参数名（断言不变）
- 原来断言警告含 `"JavaFX"` 的测试，改为断言含 `"JCEF bundle"`
- 新增 `logsWhenWindowOpens`：`UiMode.WINDOW`、`windowAvailable = true`、窗口正常启动 → INFO 日志里有 `App window opened`，并且没有 WARN
- `NoClassDefFoundError` 的样例里，类名从 `javafx/...` 换成 `org/cef/CefApp`

- [ ] **Step 2: 运行测试，确认失败**

Run: `./gradlew test -PskipFrontend --tests '*JcefBundleTest' --tests '*UiManagerTest'`
Expected: 编译失败（`JcefBundle`、`windowAvailable` 不存在）

- [ ] **Step 3: 实现**

`JcefBundle.isComplete`：`dir != null` 并且 `dir/build_meta.json` 与 `dir/install.lock` 都是普通文件。`AppProperties` 新增 `jcefDir`，KDoc 注明「安装包通过 `-Dbili-follower.jcef-dir=$APPDIR/jcef` 设置；未设置时没有窗口」。按 Interfaces 改 `resolveUiKind` 和 `UiManager`。

- [ ] **Step 4: 运行测试，确认通过**

Run: `./gradlew test -PskipFrontend`
Expected: 全部 PASS

- [ ] **Step 5: 提交**

```bash
git add src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui src/main/kotlin/io/github/lookoutldz/bilifollower/config/AppProperties.kt src/test/kotlin/io/github/lookoutldz/bilifollower/component/ui
git commit -m "refactor: 窗口是否可用改为看 JCEF 内核目录"
```

---

### Task 2: 换成 JCEF：依赖、打包和最小窗口，并验证 macOS 能启动（风险关口）

这是设计文档里「第一步就验证」的风险点。本任务结束前必须完成 Step 7 的 macOS 验证，结论写进提交说明。

**Files:**
- Modify: `gradle/libs.versions.toml`（删 JavaFX 条目，加 jcefmaven）
- Modify: `build.gradle.kts`（删 `javafxClassifier` / `javafx` 配置 / jlink `modulePath` 和 `javafx.web`；加 `jcefNatives` 配置、`jcefBundle` 任务、jpackage 参数）
- Delete: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/javafx/JavaFxWindow.kt`
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/jcef/JcefWindow.kt`
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/UiManager.kt`（窗口工厂改成 `JcefWindow(requireNotNull(properties.jcefDir), properties.dataDir, launcher, closeGuard)`；工厂只在 `JcefBundle.isComplete` 为真时调用）

**Interfaces:**
- Consumes: Task 1 的 `AppProperties.jcefDir`、`JcefBundle`
- Produces:
  - `class JcefWindow(bundleDir: Path, dataDir: Path, launcher: UrlLauncher, closeGuard: CloseGuard) : Ui`，放在 `component.ui.jcef` 包里，只由 `UiManager` 的窗口工厂引用（与 `JavaFxWindow` 一样延迟加载）
  - Gradle 任务 `jcefBundle`（类型 `Sync`）：输出 `build/jcef/bundle/`，内容是当前平台 natives jar 里那个 `.tar.gz` 解开后的内容，再加一个空的 `install.lock`。`jpackageInput` 把它放到 input 的 `jcef/` 下，app image 里就是 `$APPDIR/jcef/`

- [ ] **Step 1: 改依赖**

`libs.versions.toml`：删除 `javafx` 版本和 `javafx-*`、`jdk-jsobject` 库。新增版本 `jcefmaven = "152.0.6"`、`jcef-natives = "jcef-17e805a+cef-152.0.6+g708dc14+chromium-152.0.7977.83"`，新增库 `jcefmaven = { module = "me.friwi:jcefmaven", version.ref = "jcefmaven" }`。
`build.gradle.kts`：`implementation(libs.jcefmaven) { exclude(group = "me.friwi", module = "jogl-all"); exclude(group = "me.friwi", module = "gluegen-rt") }`。新建不传递的配置 `jcefNatives`，依赖 `"me.friwi:jcef-natives-$jcefPlatform:${libs.versions.jcef.natives.get()}"`，其中 `jcefPlatform` 按 Global Constraints 的 classifier 表。

- [ ] **Step 2: `jcefBundle` 任务和 jpackage 参数**

- `jcefBundle`：从 `zipTree(jcefNatives)` 里取唯一的 `*.tar.gz`，用 `tarTree(resources.gzip(...))` 解开，放到 `build/jcef/bundle/`，再写一个空的 `install.lock`。必须保留文件权限：macOS helper 的 `Contents/MacOS/*` 和 `libjcef.dylib` 解出来后要能执行。任务结束时检查 `build_meta.json` 存在，不存在就报错。
- `jpackageInput` 加上 `from(jcefBundle) { into("jcef") }`。
- `jlinkRuntime`：删掉 `modulePath` 和 `requiredModules` 里的 JavaFX，`extraModules` 删 `javafx.web`。`requiredModules` 改为 `listOf("java.desktop")`。jdeps 通过 runtimeClasspath 里的 `jcef-api` 能推算出它需要的模块。
- jpackage `--java-options`：把 `--enable-native-access=ALL-UNNAMED,javafx.graphics,javafx.media,javafx.web` 改为 `--enable-native-access=ALL-UNNAMED`，再加 `-Djava.awt.headless=false` 和 `-Dbili-follower.jcef-dir=$APPDIR/jcef`。macOS 另加三个 `--add-opens java.desktop/sun.awt=ALL-UNNAMED`、`--add-opens java.desktop/sun.lwawt=ALL-UNNAMED`、`--add-opens java.desktop/sun.lwawt.macosx=ALL-UNNAMED`，每个参数单独一个 `--java-options`。
- Linux 的 `--linux-package-deps` 暂时不动，Task 4 再改。

- [ ] **Step 3: 最小的 `JcefWindow`**

先只做到能显示页面：
- `start(url)`：在单独的平台线程上用 `CefAppBuilder` 初始化：`setInstallDir(bundleDir.toFile())`、`setSkipInstallation(true)`、`setMirrors(emptyList())`；`cefSettings.root_cache_path = dataDir.resolve("jcef")`；`windowless_rendering_enabled = false`；处理器用 `setAppHandler(object : MavenCefAppHandlerAdapter() {...})`，不要用 `CefApp.addAppHandler`。然后在 EDT 上建 `JFrame`（标题 `bili-follower`，图标 `/desktop/icon.png`，大小用 `fitWindowSize` 加屏幕可用区域），把 `client.createBrowser(url, false, false).uiComponent` 放进去，显示窗口。
- 沿用 `JavaFxWindow` 的启动约定：最多等 `START_TIMEOUT_SECONDS = 30`；超时或出错就抛异常，让 `UiManager` 退回浏览器；超时后才建好的窗口自己关掉。
- `close()`：不等待，在一个 daemon 线程里做 `CefApp.getInstance().dispose()` 和 `frame.dispose()`。CEF 从未初始化时什么也不做。
- 关闭按钮这时可以先直接走 `closeGuard.requestClose { true }`，完整行为在 Task 3。

- [ ] **Step 4: 本地开发方式跑一遍**

在 `build.gradle.kts` 的 `bootRun` 任务里：设置了 Gradle 属性 `-PjcefWindow` 时，`dependsOn(jcefBundle)`，并加上 jvmArgs `-Djava.awt.headless=false`、`-Dbili-follower.jcef-dir=<jcefBundle 输出目录>`，macOS 再加三个 `--add-opens`。不设这个属性时，`bootRun` 与原来完全一致。

```bash
./gradlew bootRun -PjcefWindow --args='--bili-follower.ui=window --server.port=18080'
```
Expected：出现窗口并显示整理页；日志里有 `App window opened`。不带 `-PjcefWindow` 时仍用浏览器。

- [ ] **Step 5: 打包**

Run: `./gradlew packageDist`
Expected：成功；`build/jpackage/image/BiliFollower.app/Contents/app/jcef/` 下有 `build_meta.json`、`install.lock`、`libjcef.dylib`、`Chromium Embedded Framework.framework`、`jcef Helper*.app`；`unzip -l build/libs/bili-follower.jar | grep -c jogl` 输出 `0`。

- [ ] **Step 6: 本地运行安装包**

启动 `build/jpackage/image/BiliFollower.app/Contents/MacOS/BiliFollower --server.port=18080 --bili-follower.data-dir=<临时目录>`。
Expected：窗口出现，日志里有 `App window opened`，没有 `falling back`；`pgrep -fl "jcef Helper"` 能看到渲染和 GPU 的 helper 进程。

- [ ] **Step 7: 风险关口：验证从 CI 下载的 dmg**

推送分支，等 Release workflow 的 macOS 产物 `packages-mac-aarch64`。下载 dmg（浏览器下载会带上 quarantine 属性），安装后经过一次「仍要打开」，按 Step 6 检查。
- 通过：继续。
- 不通过：照设计文档 5.5 的决定，在 README 的 macOS 安装说明里写上 `sudo xattr -cr /Applications/BiliFollower.app`（必要时再写 `sudo codesign --force --deep --sign - /Applications/BiliFollower.app`），用这些命令重新验证，直到通过；文档改动在 Task 5 一起提交，结论先记在本任务的提交说明里。

- [ ] **Step 8: 运行全部后端测试**

Run: `./gradlew test -PskipFrontend`
Expected：PASS

- [ ] **Step 9: 提交**

```bash
git add gradle/libs.versions.toml build.gradle.kts src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui
git commit -m "feat: 应用窗口改用 JCEF，安装包自带 Chromium 内核"
```

---

### Task 3: JCEF 窗口的完整行为

**Files:**
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/jcef/JcefWindow.kt`
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/jcef/JcefNavigation.kt`
- Test: `src/test/kotlin/io/github/lookoutldz/bilifollower/component/ui/jcef/JcefNavigationTest.kt`

**Interfaces:**
- Consumes: `LocalPagePolicy`、`CloseGuard.requestClose(confirm: () -> Boolean): Boolean`、`UrlLauncher.open(url)`、`fitWindowSize`
- Produces:
  - `class JcefNavigation(policy: LocalPagePolicy, openExternal: (String) -> Unit)`，两个方法不依赖 CEF 类型，方便单测：
    - `fun allowNavigation(url: String): Boolean`：本地页面返回 `true`；其他地址调用 `openExternal(url)` 并返回 `false`
    - `fun handlePopup(url: String)`：本地页面不处理，其他地址调用 `openExternal(url)`。弹窗本身一律取消
  - `JcefWindow` 实现 `Ui.show()` 和 `Ui.chooseSaveFile(suggestedName: String): Path?`

- [ ] **Step 1: 写失败的测试**

`JcefNavigationTest`（端口 9123）：
- `allowsLocalPages`：`http://localhost:9123/tasks`、`http://127.0.0.1:9123/`、`about:blank` → `true`，并且 `openExternal` 没被调用
- `sendsOtherPagesToBrowser`：`https://space.bilibili.com/1` → `false`，`openExternal` 收到这个地址
- `popupsNeverOpenInWindow`：`handlePopup("https://www.bilibili.com/video/BV1")` 把地址交给 `openExternal`；`handlePopup("http://localhost:9123/")` 不调用 `openExternal`

- [ ] **Step 2: 运行测试，确认失败**

Run: `./gradlew test -PskipFrontend --tests '*JcefNavigationTest'`
Expected：编译失败（`JcefNavigation` 不存在）

- [ ] **Step 3: 实现 `JcefNavigation`，然后接入 `JcefWindow`**

- 导航：`CefRequestHandlerAdapter.onBeforeBrowse` 在 `!navigation.allowNavigation(url)` 时返回 `true`（取消）。弹窗：`CefLifeSpanHandlerAdapter.onBeforePopup` 先调 `handlePopup`，然后始终返回 `true`（取消）。外部地址在虚拟线程里交给 `UrlLauncher`，失败只记警告（同 `JavaFxWindow.openInBrowser`）。
- 关闭：`JFrame` 设 `DO_NOTHING_ON_CLOSE`，`windowClosing` 走 `requestClose`。macOS 上 `Desktop.getDesktop().setQuitHandler { _, response -> response.cancelQuit(); 在 EDT 上 requestClose }`（不支持时跳过）。`requestClose` 沿用 `JavaFxWindow` 的写法：防重入，`closeGuard.requestClose { confirmQuit() }` 返回 `true` 时立即 `frame.isVisible = false`。`confirmQuit()` 用 `JOptionPane.showOptionDialog`，文案和按钮见 Global Constraints，默认选中「取消」。
- `show()`：在 EDT 上，`frame.extendedState` 去掉 `ICONIFIED`，`isVisible = true`、`toFront()`，再短暂置顶后取消（`isAlwaysOnTop = true` / `false`）。
- `chooseSaveFile`：在 EDT 上用 `java.awt.FileDialog(frame, "导出关注列表", FileDialog.SAVE)`，初始文件名为 `suggestedName`，`setFilenameFilter` 只认 `.json`；取消返回 `null`。从非 EDT 线程调用时用 `SwingUtilities.invokeAndWait` 拿结果。

- [ ] **Step 4: 运行测试，确认通过**

Run: `./gradlew test -PskipFrontend`
Expected：PASS

- [ ] **Step 5: 手动验证（用 Task 2 Step 4 的开发方式启动）**

逐条检查，结果写进提交说明：
- 抽屉里的空间页和视频链接（`target="_blank"`）在系统浏览器里打开，窗口留在原页面
- 没有任务时关窗口直接退出；有任务时弹确认框，点「取消」窗口保留，点「退出」窗口立即消失、进程退出；macOS 上 Cmd+Q 同样处理
- 窗口最小化后再启动一次应用，窗口恢复并到最前，第二个进程退出
- 设置页「导出」弹出另存为对话框，保存的 JSON 内容正确；取消时什么也不发生
- 导入对话框的 `<input type="file">` 能选文件并预览。不能的话，按原设计 5.5 加后端「打开」对话框（另起一个提交）
- 重启应用后主题等页面设置保留（数据在 `<data-dir>/jcef/`）

- [ ] **Step 6: 提交**

```bash
git add src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/jcef src/test/kotlin/io/github/lookoutldz/bilifollower/component/ui/jcef
git commit -m "feat: JCEF 窗口支持外部链接、关闭确认、切回窗口和另存为"
```

---

### Task 4: Linux 依赖、冒烟测试和 CI 窗口检查

**Files:**
- Modify: `build.gradle.kts`（`--linux-package-deps`）
- Modify: `scripts/smoke-test.sh`
- Create: `scripts/window-test.sh`
- Modify: `.github/workflows/release.yml`

**Interfaces:**
- Consumes: 日志 `App window opened`（Task 1），回退日志里的 `falling back to the browser`（`UiManager` 现有），日志 `Show requested by another launch`（现有）

- [ ] **Step 1: deb 依赖**

`--linux-package-deps` 改为（先用这个列表，Step 5 验证后再调整）：
`libnss3, libnspr4, libatk1.0-0t64 | libatk1.0-0, libatk-bridge2.0-0t64 | libatk-bridge2.0-0, libcups2t64 | libcups2, libdrm2, libgbm1, libxkbcommon0, libxcomposite1, libxdamage1, libxfixes3, libxrandr2, libpango-1.0-0, libcairo2, libasound2t64 | libasound2, libxtst6, libxi6, libxrender1`
注释改成「What the JCEF window needs from the system」。

- [ ] **Step 2: 冒烟测试检查内核目录**

`smoke-test.sh` 启动前，从启动器所在目录往上（最多 4 层）找 `*/jcef/install.lock` 和同目录的 `build_meta.json`；找不到就 `fail "the package has no complete JCEF bundle"`；找到则输出 `OK jcef bundle`。脚本顶部注释同步更新。

- [ ] **Step 3: `scripts/window-test.sh <launcher>`**

结构参照 `smoke-test.sh`（临时数据目录、端口 `${WINDOW_TEST_PORT:-18099}`、`fail` 打印日志尾部）。步骤：
1. 用 `--bili-follower.ui=window` 启动
2. 90 秒内页面能访问
3. 60 秒内日志出现 `App window opened`；日志里出现 `falling back to the browser` 就失败
4. 第二次启动同一数据目录：第二个进程自行退出，日志出现 `Show requested by another launch`
5. `POST /api/app:quit`（带 `X-Bili-Follower: 1`），期望 202；60 秒内页面不可访问；30 秒内进程退出
6. 进程退出后 10 秒内，app image 里的 helper 进程全部结束：macOS 用 `pgrep -f "<image 路径>.*jcef Helper"` 查不到；Windows 用 `tasklist //FI "IMAGENAME eq jcef_helper.exe"` 查不到（先在 Windows 的 app image 里确认 helper 的实际文件名；如果不是 `jcef_helper.exe`，改用实际文件名）

最后输出 `Window test passed`。

- [ ] **Step 4: 工作流**

在 `release.yml` 的 `package` job 中，`Smoke test` 之后加一步 `Window test`：`if: runner.os != 'Linux'`，执行 `scripts/window-test.sh "${{ matrix.launcher }}"`。不新增任何安装或下载步骤。

- [ ] **Step 5: 验证**

- 本地：`scripts/smoke-test.sh build/jpackage/image/BiliFollower.app/Contents/MacOS/BiliFollower` 和 `scripts/window-test.sh` 同一路径，都通过
- CI：推送后三平台 `package` job 全绿；macOS 和 Windows 的 `Window test` 通过
- Linux 手动：在干净的 Ubuntu 24.04 和 Debian 12 上 `sudo apt install ./bili-follower_*.deb` 能装上，桌面会话里打开应用能看到窗口（日志有 `App window opened`）。缺库时按报错补进 Step 1 的列表

- [ ] **Step 6: 提交**

```bash
git add build.gradle.kts scripts/smoke-test.sh scripts/window-test.sh .github/workflows/release.yml
git commit -m "ci: 检查安装包自带 JCEF 内核并在 macOS/Windows 上验证窗口能启动"
```

---

### Task 5: 文档与原 bug 的最终验证

**Files:**
- Modify: `README.md`（第 24、51、63 行附近）
- Modify: `docs/superpowers/specs/2026-12-03-desktop-window-design.md`（状态行）
- Modify: `AGENTS.md`（只在命令或说明里提到 JavaFX 时修改）

- [ ] **Step 1: README**

- 第 24 行：去掉「首次启动会在 `~/.openjfx/cache` 生成 JavaFX 缓存」，改为「安装包内含 Chromium 内核（JCEF）」。Task 2 Step 7 用到了 `xattr` 命令的话，在 macOS 安装说明里写上那条命令和一句原因。
- 第 51 行：`auto`（默认）在安装包自带窗口组件时显示应用窗口，否则用默认浏览器打开；`java -jar` 和开发模式没有窗口组件，所以 `auto` 会用浏览器。
- 第 63 行：「内含 JavaFX（OpenJFX…）」改为「内含 JCEF（Chromium 内核，从 Maven Central 获取）」，体积按 Task 2 实际打出来的 dmg/msi/deb 大小填写。

- [ ] **Step 2: 原设计文档状态**

`2026-12-03-desktop-window-design.md` 的「状态」改为：`界面载体已由 2026-12-04-jcef-window-design.md 取代（JavaFX WebView → JCEF），其余行为设计仍有效`。

- [ ] **Step 3: 原 bug 的最终验证**

用 CI 打出的安装包，在 macOS 和 Windows 上分别验证（Windows 可以用 hosts.yaml 里的 `pc-GpuWin`，或由用户在自己的 Windows 上验证），浅色、深色主题各一遍：
- 整理页滚动卡片网格，每一行都完整，没有缺失、半尺寸或错位的卡片
- 「获取视频 → 从关注动态获取」打开弹窗，鼠标依次悬停「正常节奏」「夜间慢速」「取消」「开始」，弹窗不透明、内容不错位（不要点「开始」）
- 下拉菜单、tooltip、分组弹窗显示正常

- [ ] **Step 4: 提交**

```bash
git add README.md docs/superpowers/specs/2026-12-03-desktop-window-design.md AGENTS.md
git commit -m "docs: 安装包窗口改为 JCEF 的说明"
```
