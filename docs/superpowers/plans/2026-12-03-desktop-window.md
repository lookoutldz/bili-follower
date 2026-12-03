# 安装包自带窗口 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 安装包启动后在 JavaFX WebView 窗口里显示页面，关窗口即退出；`java -jar` 与开发模式保持浏览器。

**Architecture:** 原来的 `BrowserOpener` 换成一个 `Ui` 抽象（`BrowserUi` / `NoUi` / `JavaFxWindow`），由 `UiManager` 按配置 `bili-follower.ui` 和运行时有没有 JavaFX 决定用哪一个，窗口起不来时退回浏览器。重复启动改为 `POST /api/app:show`，让运行中的实例自己去显示。JavaFX 只作为编译期依赖，打包时由 jlink 从 Maven Central 的 OpenJFX jar 链接进运行时。

**Tech Stack:** Kotlin、Spring Boot 4.2、OpenJFX 25.0.5.1（Maven Central，按平台 classifier）、Vue 3 + @tanstack/vue-query、jlink/jpackage。

**Spec:** `docs/superpowers/specs/2026-12-03-desktop-window-design.md`

## Global Constraints

- OpenJFX 版本 `25.0.5.1`，只从 Maven Central 获取；不新增其他下载源，CI 不新增下载步骤。
- JavaFX 不进入 boot jar；`java -jar bili-follower.jar` 在不带 JavaFX 的 JDK 上必须照常启动，`bootRun` 与测试不依赖 JavaFX。
- 引用 JavaFX 类的代码只放在 `component/ui/javafx/` 包里，只在 JavaFX 可用时才被加载。
- 不在页面里注入 JS→Java 桥。
- 配置项 `bili-follower.ui`：`auto`（默认）/ `window` / `browser` / `none`，取代 `bili-follower.open-browser`（直接删除旧项，允许破坏性变更）。
- 窗口模式下只显示 `http://localhost:<port>/` 与 `http://127.0.0.1:<port>/` 下的页面，其余地址交给系统浏览器。
- 确认框文案：标题「退出 bili-follower」，正文「有任务正在运行。退出后任务会暂停，下次打开应用时继续。」，按钮「退出」「取消」。
- 「任务在运行」= 存在 `JobStatus.isActive` 的任务（`RUNNING` 或 `COOLDOWN`）。
- 面向用户的文字用中文；提交信息用 Conventional Commits + 中文描述。
- 后端测试 `./gradlew test -PskipFrontend`，前端测试 `cd frontend && pnpm test`。

## Review Focus

- JavaFX 在但窗口起不来（无图形环境、缺系统库、启动卡住）→ 退回浏览器，进程不挂起、不残留。由 Task 1 `windowFailureFallsBackToBrowser` 测试兜底，超时由 Task 5 的 30 秒等待兜底。
- 重复启动时运行中实例正在退出或连不上 → 第二个进程照常安静退出。由 Task 2 `notifierFailureStillStopsTheSecondCopy`、`notifyingAClosedPortDoesNotThrow` 测试兜底。
- 外链伪装成本地（`http://localhost.evil.com:<port>/`、别的端口、https）→ 一律交给系统浏览器，不在窗口里打开。由 Task 4 `LocalPagePolicyTest` 测试兜底。
- 导出时用户在另存为对话框点取消 → 不写文件、不弹成功提示；浏览器模式的导出不变。由 Task 3 `saveCancelledReturnsNoContent`、`saveOutsideTheWindowIsRejected` 和前端 `exportFollowings` 测试兜底。
- 任务处于 `COOLDOWN`（冷却等待，不是 `RUNNING`）时关窗口 → 也要确认。由 Task 4 `cooldownJobAlsoAsks` 测试兜底。

---

### Task 1: 界面抽象与 `bili-follower.ui` 配置

**Files:**
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/UiMode.kt`
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/Ui.kt`
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/UiManager.kt`
- Rename: `component/BrowserOpener.kt` → `component/UrlLauncher.kt`（保留 `UrlLauncher`、`SystemUrlLauncher`，删除 `BrowserOpener` 类）
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/config/AppProperties.kt`
- Modify: `src/main/resources/application-dev.yml`（`open-browser: false` → `ui: none`）
- Modify: `src/test/resources/application.properties`（→ `bili-follower.ui=none`）
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/InstanceLock.kt`（构造参数 `BrowserOpener` 改为 `UrlLauncher`，lock 被占时 `runCatching { launcher.open(url) }`；这是过渡写法，Task 2 会换成通知运行中的实例）
- Rename test: `BrowserOpenerTest.kt` → `UrlLauncherTest.kt`（只保留 `SystemUrlLauncher` 的用例）
- Test: `src/test/kotlin/io/github/lookoutldz/bilifollower/component/ui/UiManagerTest.kt`
- Modify test: `InstanceLockTest.kt`（适配新构造参数）

**Interfaces:**
- Produces:
  - `enum class UiMode { AUTO, WINDOW, BROWSER, NONE }`（Spring 宽松绑定，配置里写小写）
  - `enum class UiKind { WINDOW, BROWSER, NONE }`
  - `fun resolveUiKind(mode: UiMode, javafxAvailable: Boolean): UiKind`
  - `interface Ui { fun start(url: String); fun show(); fun chooseSaveFile(suggestedName: String): Path? = throw UnsupportedOperationException("Only the app window can show a save dialog"); fun close() {} }` —— `start` 无法启动时抛异常；`show` 把界面带回用户面前。
  - `class BrowserUi(launcher: UrlLauncher) : Ui` —— `start`/`show` 都打开记下的地址，失败只记 warn（文案同原 `BrowserOpener`）。
  - `object NoUi : Ui`
  - `@Component class UiManager internal constructor(properties: AppProperties, browser: () -> Ui, window: () -> Ui, javafxAvailable: () -> Boolean) : DisposableBean`
    - `val kind: UiKind`（当前实际生效的界面）
    - `@EventListener fun onReady(event: ApplicationReadyEvent)` → `start("http://localhost:$port/")`
    - `fun start(url: String)`、`fun show()`
    - `fun chooseSaveFile(suggestedName: String): Path?` —— `kind != WINDOW` 时抛 `BadRequestException("只有应用窗口支持另存为")`
    - `destroy()` → 当前 `Ui.close()`
    - `@Autowired constructor(properties: AppProperties, launcher: UrlLauncher)`：`browser = { BrowserUi(launcher) }`，`window = { error("JavaFX window is not available") }`（Task 5 替换），`javafxAvailable = { ModuleLayer.boot().findModule("javafx.web").isPresent }`
  - `AppProperties.ui: UiMode = UiMode.AUTO`（删除 `openBrowser`）

- [ ] **Step 1: 写失败的测试 `UiManagerTest`**

```kotlin
@Test fun resolvesEveryMode() {
    assertEquals(UiKind.WINDOW, resolveUiKind(UiMode.AUTO, javafxAvailable = true))
    assertEquals(UiKind.BROWSER, resolveUiKind(UiMode.AUTO, javafxAvailable = false))
    assertEquals(UiKind.WINDOW, resolveUiKind(UiMode.WINDOW, javafxAvailable = true))
    assertEquals(UiKind.BROWSER, resolveUiKind(UiMode.WINDOW, javafxAvailable = false))
    assertEquals(UiKind.BROWSER, resolveUiKind(UiMode.BROWSER, javafxAvailable = true))
    assertEquals(UiKind.NONE, resolveUiKind(UiMode.NONE, javafxAvailable = true))
}
@Test fun windowModeStartsTheWindow()          // fake window 记录 start("http://localhost:9123/")；kind == WINDOW；browser 未被调用
@Test fun windowFailureFallsBackToBrowser()    // fake window.start 抛异常 → browser.start 收到同一地址；kind == BROWSER
@Test fun showGoesToTheActiveUi()              // start 之后 show() → 当前 Ui 的 show 被调用一次
@Test fun noneModeShowsNothing()               // ui = NONE：start/show 不调用 browser 和 window
@Test fun saveDialogOnlyInTheWindow()          // kind == BROWSER 时 chooseSaveFile 抛 BadRequestException，message == "只有应用窗口支持另存为"
```

用记录调用的 fake `Ui` 实现；`onReady` 的端口取法沿用原 `BrowserOpenerTest.event(port)` 的 mock 写法（移到本测试里）。

- [ ] **Step 2: 运行测试，确认失败**

Run: `./gradlew test -PskipFrontend --tests '*UiManagerTest'`
Expected: 编译失败（`UiManager` 等未定义）

- [ ] **Step 3: 实现 `UiMode.kt`、`Ui.kt`、`UiManager.kt`，修改 `AppProperties`、两个配置文件、`InstanceLock` 构造，重命名 `UrlLauncher.kt` 与 `UrlLauncherTest.kt`**

`UiManager.start` 捕获 window 的任何 `Exception`，记 warn 「Could not open the app window, falling back to the browser」后改用 browser。

- [ ] **Step 4: 运行全部后端测试**

Run: `./gradlew test -PskipFrontend`
Expected: BUILD SUCCESSFUL

- [ ] **Step 5: 提交**

```bash
git add -A src
git commit -m "refactor: 以 Ui 抽象和 bili-follower.ui 配置取代 BrowserOpener"
```

---

### Task 2: 重复启动改为通知运行中的实例，新增应用信息接口

**Files:**
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/RunningInstanceNotifier.kt`
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/dto/AppInfoResponse.kt`
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/InstanceLock.kt`
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/controller/AppController.kt`
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/config/AnotherInstanceFailureAnalyzer.kt`（文案改为「已把运行中的实例调到前面」之意，英文日志）
- Test: `src/test/kotlin/io/github/lookoutldz/bilifollower/component/RunningInstanceNotifierTest.kt`
- Modify test: `InstanceLockTest.kt`、`controller/AppControllerTest.kt`

**Interfaces:**
- Consumes: `UiManager.show()`、`UiManager.kind`（Task 1）
- Produces:
  - `fun interface RunningInstanceNotifier { fun show(baseUrl: String) }` —— 失败不抛出
  - `@Component class HttpRunningInstanceNotifier : RunningInstanceNotifier` —— 用 `java.net.http.HttpClient` 发 `POST ${baseUrl}api/app:show`，带 `X-Bili-Follower: 1`（`ClientHeader.NAME/VALUE`），连接和请求超时各 5 秒；任何异常记 warn 后返回
  - `InstanceLock(properties: AppProperties, notifier: RunningInstanceNotifier)` —— lock 被占时 `runningUrl()?.let(notifier::show)`，然后照旧抛 `AnotherInstanceRunningException`
  - `data class AppInfoResponse(val ui: UiKind)`
  - `GET /api/app` → `AppInfoResponse(uiManager.kind)`（JSON `{"ui":"WINDOW"}`）
  - `POST /api/app:show` → 204，记 info 日志 `Show requested by another launch` 后调 `uiManager.show()`

- [ ] **Step 1: 写失败的测试**

`InstanceLockTest`：
```kotlin
@Test fun secondCopyNotifiesTheRunningInstanceAndStops()   // first.publish("http://localhost:9123/") → 第二个 lock 抛 AnotherInstanceRunningException，notified == listOf("http://localhost:9123/")
@Test fun notifierFailureStillStopsTheSecondCopy()         // notifier 抛 RuntimeException（模拟意外）→ 仍抛 AnotherInstanceRunningException
```
（原来带 `openBrowser = false` 的用例删除。）

`RunningInstanceNotifierTest`（用 `com.sun.net.httpserver.HttpServer` 起本地服务）：
```kotlin
@Test fun postsShowWithTheClientHeader()   // 收到 method == "POST"、path == "/api/app:show"、header X-Bili-Follower == "1"
@Test fun notifyingAClosedPortDoesNotThrow() // show("http://127.0.0.1:<空闲端口>/") 正常返回
```

`AppControllerTest`（`@MockitoBean UiManager`）：
```kotlin
@Test fun appInfoReportsTheUiKind()         // kind 返回 WINDOW → GET /api/app 带头 → 200，jsonPath("$.ui") == "WINDOW"
@Test fun showIsNoContentAndShowsTheUi()    // POST /api/app:show 带头 → 204，verify(ui).show()
@Test fun showWithoutClientHeaderIsRejected() // 403，verify(ui, never()).show()
```

- [ ] **Step 2: 运行测试，确认失败**

Run: `./gradlew test -PskipFrontend --tests '*InstanceLockTest' --tests '*RunningInstanceNotifierTest' --tests '*AppControllerTest'`
Expected: 编译失败

- [ ] **Step 3: 实现上述 Interfaces；`InstanceLock` 对 notifier 的调用包在 `runCatching` 里**

- [ ] **Step 4: 运行全部后端测试**

Run: `./gradlew test -PskipFrontend`
Expected: BUILD SUCCESSFUL

- [ ] **Step 5: 提交**

```bash
git add -A src
git commit -m "feat: 重复启动时通知运行中的实例显示界面，新增应用信息接口"
```

---

### Task 3: 窗口模式下的「另存为」导出（后端 + 前端）

**Files:**
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/service/ExportService.kt`（新增文件名方法）
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/controller/ImportExportController.kt`
- Create: `frontend/src/composables/useAppInfo.ts`
- Create: `frontend/src/lib/exportFollowings.ts`
- Create: `frontend/src/lib/exportFollowings.test.ts`
- Modify: `frontend/src/lib/types.ts`（`AppInfo`、`UiKind`）
- Modify: `frontend/src/pages/SettingsPage.vue`（导出 mutation 改用 `exportFollowings`）
- Modify test: `src/test/kotlin/io/github/lookoutldz/bilifollower/controller/ImportExportControllerTest.kt`

**Interfaces:**
- Consumes: `UiManager.chooseSaveFile(suggestedName: String): Path?`（Task 1），`GET /api/app`（Task 2）
- Produces:
  - `ExportService.fileName(file: ExportFile): String` —— 把控制器里现有的 `bili-follower-yyyyMMdd-HHmm.json`（本地时区）逻辑移过来，`GET /api/export` 改用它
  - `POST /api/export:save` → 弹另存为；选了路径就用应用的 `ObjectMapper` 把 `ExportFile` 写进去，返回 200 `{"path":"<绝对路径>"}`；用户取消返回 204；非窗口模式由 `chooseSaveFile` 抛出的 `BadRequestException` 变成 400。写文件的 `IOException` 转成 `BadRequestException("无法写入 <路径>")`
  - 前端 `type UiKind = 'WINDOW' | 'BROWSER' | 'NONE'`、`interface AppInfo { ui: UiKind }`
  - `useAppInfo()`：`queryKey: ['app-info']`，`api<AppInfo>('/api/app')`，`staleTime: Infinity`
  - `type ExportOutcome = { kind: 'downloaded'; filename: string } | { kind: 'saved'; path: string } | { kind: 'cancelled' }`
  - `exportFollowings(ui: UiKind): Promise<ExportOutcome>` —— `WINDOW` 走 `api<{ path: string } | undefined>('/api/export:save', { method: 'POST' })`；其他走原来的 `apiBlob` + 隐藏 `<a download>`（把 SettingsPage 里的 DOM 代码搬进来）
  - SettingsPage 提示：`downloaded` → `已导出 ${filename}`（原文案），`saved` → `已导出到 ${path}`，`cancelled` → 不提示

- [ ] **Step 1: 写失败的后端测试（`ImportExportControllerTest`，`@MockitoBean UiManager`）**

```kotlin
@Test fun saveWritesTheExportToTheChosenFile()  // chooseSaveFile(any) 返回 tempDir/out.json → 200，jsonPath("$.path") == 该路径；文件内容可被解析为 ExportFile 且 version 与 GET /api/export 一致
@Test fun saveSuggestsTheTimestampedName()      // 捕获 chooseSaveFile 参数，匹配 Regex("""bili-follower-\d{8}-\d{4}\.json""")
@Test fun saveCancelledReturnsNoContent()       // 返回 null → 204，tempDir 中无文件
@Test fun saveOutsideTheWindowIsRejected()      // 抛 BadRequestException("只有应用窗口支持另存为") → 400，jsonPath("$.message") == "只有应用窗口支持另存为"
```

- [ ] **Step 2: 运行，确认失败**

Run: `./gradlew test -PskipFrontend --tests '*ImportExportControllerTest'`
Expected: FAIL（404 / 方法不存在）

- [ ] **Step 3: 实现后端部分**

- [ ] **Step 4: 运行后端测试**

Run: `./gradlew test -PskipFrontend`
Expected: BUILD SUCCESSFUL

- [ ] **Step 5: 写失败的前端测试 `exportFollowings.test.ts`**（`vi.mock('./api')` 替换 `api` 和 `apiBlob`）

```ts
it('窗口模式调用另存为接口并返回路径')     // api 解析为 { path: '/tmp/a.json' } → { kind: 'saved', path: '/tmp/a.json' }；api 被以 ('/api/export:save', { method: 'POST' }) 调用；apiBlob 未调用
it('窗口模式取消另存为时返回 cancelled')   // api 解析为 undefined → { kind: 'cancelled' }
it('浏览器模式沿用下载')                   // apiBlob 解析为 { blob, filename: 'x.json' } → { kind: 'downloaded', filename: 'x.json' }；URL.createObjectURL 被调用一次
```

- [ ] **Step 6: 运行，确认失败**

Run: `cd frontend && pnpm test -- exportFollowings`
Expected: FAIL（模块不存在）

- [ ] **Step 7: 实现 `types.ts`、`useAppInfo.ts`、`exportFollowings.ts`，改 `SettingsPage.vue`**（`useAppInfo` 未加载完成时按 `BROWSER` 处理）

- [ ] **Step 8: 运行前端测试和类型检查**

Run: `cd frontend && pnpm test && pnpm build`
Expected: 全部通过，构建成功

- [ ] **Step 9: 提交**

```bash
git add -A src frontend/src
git commit -m "feat: 窗口模式下导出关注列表改为系统另存为对话框"
```

---

### Task 4: 关闭确认与本地页面判定（不依赖 JavaFX 的逻辑）

**Files:**
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/CloseGuard.kt`
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/LocalPagePolicy.kt`
- Test: `src/test/kotlin/io/github/lookoutldz/bilifollower/component/ui/CloseGuardTest.kt`
- Test: `src/test/kotlin/io/github/lookoutldz/bilifollower/component/ui/LocalPagePolicyTest.kt`

**Interfaces:**
- Produces:
  - `@Component class CloseGuard internal constructor(activeJobs: () -> Boolean, quit: () -> Unit)`
    - `@Autowired constructor(jobs: JobRepository, shutdown: ApplicationShutdown)`：`activeJobs = { jobs.findByStatusIn(JobStatus.entries.filter { it.isActive }).isNotEmpty() }`，`quit = shutdown::request`
    - `fun requestClose(confirm: () -> Boolean)` —— 无活动任务直接 `quit()` 且不调用 `confirm`；有则 `confirm()` 为 true 才 `quit()`
  - `class LocalPagePolicy(port: Int) { fun isLocal(url: String): Boolean }` —— 仅当 scheme 为 `http`、host 为 `localhost` 或 `127.0.0.1`（不区分大小写）、端口等于 `port`、且没有 userInfo 时为 true；`about:blank` 为 true；解析失败为 false

- [ ] **Step 1: 写失败的测试**

```kotlin
// CloseGuardTest
@Test fun noActiveJobQuitsWithoutAsking()   // activeJobs=false → quit 调用 1 次，confirm 调用 0 次
@Test fun activeJobAsksAndQuitsOnConfirm()  // activeJobs=true, confirm=true → quit 1 次
@Test fun activeJobAsksAndStaysOnCancel()   // activeJobs=true, confirm=false → quit 0 次
@Test fun cooldownJobAlsoAsks()             // 用 @Autowired 构造 + mock JobRepository：findByStatusIn([RUNNING, COOLDOWN]) 返回一个 COOLDOWN 任务 → confirm 被调用
```

```kotlin
// LocalPagePolicyTest，port = 9123
true:  "http://localhost:9123/", "http://localhost:9123/tasks?x=1", "http://127.0.0.1:9123/settings", "http://LOCALHOST:9123/", "about:blank"
false: "http://localhost:9124/", "https://localhost:9123/", "http://localhost.evil.com:9123/", "http://evil.com@localhost:9123/",
       "https://space.bilibili.com/1", "https://www.bilibili.com/video/BV1xx", "blob:http://localhost:9123/abc", "javascript:alert(1)", "not a url"
```

- [ ] **Step 2: 运行，确认失败**

Run: `./gradlew test -PskipFrontend --tests '*CloseGuardTest' --tests '*LocalPagePolicyTest'`
Expected: 编译失败

- [ ] **Step 3: 实现 `CloseGuard`、`LocalPagePolicy`**

- [ ] **Step 4: 运行，确认通过**

Run: `./gradlew test -PskipFrontend`
Expected: BUILD SUCCESSFUL

- [ ] **Step 5: 提交**

```bash
git add -A src
git commit -m "feat: 新增关窗口时的任务确认与本地页面判定"
```

---

### Task 5: JavaFX 依赖、窗口实现与打包

**Files:**
- Modify: `gradle/libs.versions.toml`（`javafx = "25.0.5.1"`；库 `javafx-base`、`javafx-graphics`、`javafx-controls`、`javafx-media`、`javafx-web`、`jdk-jsobject`，group `org.openjfx`）
- Modify: `build.gradle.kts`
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/javafx/JavaFxWindow.kt`
- Create: `src/main/resources/desktop/icon.png`（256×256，由 `frontend/public/favicon.svg` 转换，工具不限，生成后提交）
- Modify: `src/main/kotlin/io/github/lookoutldz/bilifollower/component/ui/UiManager.kt`（`@Autowired` 构造的 window 工厂）

**Interfaces:**
- Consumes: `Ui`（Task 1）、`CloseGuard.requestClose`、`LocalPagePolicy`（Task 4）、`UrlLauncher`
- Produces:
  - `class JavaFxWindow(dataDir: Path, launcher: UrlLauncher, closeGuard: CloseGuard) : Ui`
  - `UiManager` 的 `@Autowired constructor(properties: AppProperties, launcher: UrlLauncher, closeGuard: CloseGuard)`，`window = { JavaFxWindow(properties.dataDir, launcher, closeGuard) }`

**build.gradle.kts 的决定：**
- 把 `osName`/`isMac`/`isWindows`/`arch` 的检测移到 `dependencies` 之前；新增 `javafxClassifier`：mac+arm64 → `mac-aarch64`，mac → `mac`，windows → `win`，linux+arm64 → `linux-aarch64`，其他 → `linux`。
- `val javafx by configurations.creating { isTransitive = false }`，六个库都用 `variantOf(...) { classifier(javafxClassifier) }` 加入；`configurations.compileOnly { extendsFrom(javafx) }`。不加入 `implementation`/`runtimeOnly`/`testImplementation`。
- `JlinkRuntime` 新增 `@get:Classpath abstract val modulePath: ConfigurableFileCollection` 与 `@get:Input abstract val requiredModules: ListProperty<String>`：非空时给 jlink 加 `--module-path`；`extraModules` 追加 `javafx.web`；链接后读 `<output>/release` 的 `MODULES=` 行，缺少 `requiredModules` 里任何一个就 `check` 失败（`requiredModules = listOf("javafx.web", "javafx.controls")`）。`jlinkRuntime` 配置 `modulePath.from(javafx)`。
- `jpackageImage` 的 `--java-options` 从 `--enable-native-access=ALL-UNNAMED` 改为 `--enable-native-access=ALL-UNNAMED,javafx.graphics,javafx.media,javafx.web`；若启动时 stderr 仍有 JavaFX 相关 `WARNING`（如 `sun.misc.Unsafe`），再加 `--sun-misc-unsafe-memory-access=allow`，以 Step 6 实测为准。
- Linux deb 追加 `--linux-package-deps "libgtk-3-0, libxtst6, libxxf86vm1, libgl1, libxslt1.1"`。

**JavaFxWindow 的决定：**
- `start(url)`：`Platform.startup`（只调用一次）后 `Platform.setImplicitExit(false)`；在 FX 线程建 `WebView`，`engine.userDataDirectory = dataDir/webview`（主题等 localStorage 跨启动保留），`Stage` 标题 `bili-follower`、初始 1280×820、最小 960×640、图标 `/desktop/icon.png`，居中显示后 `engine.load(url)`。调用线程用 `CompletableFuture` 最多等 30 秒到窗口显示，超时或任何异常都抛出（交给 `UiManager` 退回浏览器）。
- 外链：`engine.createPopupHandler` 返回一个临时 `WebEngine`，监听其 `locationProperty`，拿到第一个非空地址就交给 `launcher.open` 并丢弃；主 `engine.locationProperty` 变成 `!policy.isLocal(new)` 时交给 `launcher.open(new)`，并 `engine.load(上一个本地地址)`。`launcher.open` 放到非 FX 线程执行。
- 关闭：`stage.onCloseRequest` 里 `event.consume()`，调 `closeGuard.requestClose { 在 FX 线程弹 Alert(CONFIRMATION).showAndWait()，返回是否点了「退出」 }`，文案见 Global Constraints。
- `show()`：`Platform.runLater { stage.isIconified = false; stage.show(); stage.toFront(); stage.isAlwaysOnTop = true; stage.isAlwaysOnTop = false }`。
- `chooseSaveFile(name)`：在 FX 线程用 `FileChooser`（标题「导出关注列表」，`initialFileName = name`，扩展名过滤 `JSON (*.json)`）`showSaveDialog(stage)`，调用线程用 `CompletableFuture` 等结果（不设超时），返回 `Path?`。
- `close()`：`Platform.exit()`。

- [ ] **Step 1: 改 `libs.versions.toml` 与 `build.gradle.kts`，实现 `JavaFxWindow`，接上 `UiManager` 工厂，生成并放入图标**

- [ ] **Step 2: 确认普通构建和测试不依赖 JavaFX**

Run: `./gradlew test -PskipFrontend && ./gradlew bootJar && unzip -l build/libs/bili-follower.jar | grep -E 'BOOT-INF/lib/(javafx|jdk-jsobject)'`
Expected: 测试通过；最后的 grep 没有任何输出（OpenJFX 的 jar 没进 boot jar）

- [ ] **Step 3: 确认 `java -jar` 在无 JavaFX 的 JDK 上仍走浏览器**

Run: `java -jar build/libs/bili-follower.jar --server.port=18190 --bili-follower.data-dir=$(mktemp -d) --bili-follower.ui=auto`，另开终端 `curl -s -H 'X-Bili-Follower: 1' http://127.0.0.1:18190/api/app`，然后 `curl -s -X POST -H 'X-Bili-Follower: 1' http://127.0.0.1:18190/api/app:quit`
Expected: 浏览器打开页面；`/api/app` 返回 `{"ui":"BROWSER"}`；进程退出

- [ ] **Step 4: 打本机安装包**

Run: `./gradlew packageDist`
Expected: 日志 `Linking runtime with modules:` 含 `javafx.web`；`release` 检查通过；`build/dist/` 生成 dmg

- [ ] **Step 5: 启动打包出的程序，确认窗口出现**

Run: `build/jpackage/image/BiliFollower.app/Contents/MacOS/BiliFollower --server.port=18191 --bili-follower.data-dir=$(mktemp -d)`
Expected: 出现 `bili-follower` 窗口并显示登录页；`curl -s -H 'X-Bili-Follower: 1' http://127.0.0.1:18191/api/app` 返回 `{"ui":"WINDOW"}`

- [ ] **Step 6: 检查启动输出无 JavaFX 警告**

Expected: Step 5 的终端输出中没有 `WARNING:` 行（有则按上面的 `--java-options` 规则补参数，重做 Step 4–6）

- [ ] **Step 7: 提交**

```bash
git add gradle/libs.versions.toml build.gradle.kts src
git commit -m "feat: 安装包使用 JavaFX WebView 窗口显示页面"
```

---

### Task 6: 冒烟测试、文档与手动验证

**Files:**
- Modify: `scripts/smoke-test.sh`
- Modify: `README.md`
- Modify: `docs/superpowers/specs/2026-12-03-desktop-window-design.md`（5.5 中默认文件名改为与现有导出一致的 `bili-follower-yyyyMMdd-HHmm.json`，接口名改为 `POST /api/export:save`）

**决定：**
- `smoke-test.sh` 的 `start()` 用 `--bili-follower.ui=none` 代替 `--bili-follower.open-browser=false`；单实例检查之后加：`grep -q "Show requested by another launch" "$data_dir/logs/bili-follower.log" || fail "a second launch did not ask the running instance to show itself"`；头部注释同步更新。
- README：安装包段落改为「打开后显示应用窗口；关闭窗口即退出程序，有任务在运行时会先确认；应用已在运行时再次打开，会切回已有窗口；首次启动会在 `~/.openjfx/cache` 生成 JavaFX 缓存」；第 51 行改为 `--bili-follower.ui=none`（并说明 `auto`/`window`/`browser`/`none`）；「打包」一节提到安装包内含 JavaFX、体积增大。

- [ ] **Step 1: 修改 `smoke-test.sh`、README、spec**

- [ ] **Step 2: 对本机安装包跑冒烟测试**

Run: `scripts/smoke-test.sh build/jpackage/image/BiliFollower.app/Contents/MacOS/BiliFollower`
Expected: 最后一行 `Smoke test passed`

- [ ] **Step 3: 手动验证（macOS，打包出的程序，真实数据目录之外的临时目录）**，逐项记录结果：
  1. 扫码登录可用；页面实时更新（任务进度）正常
  2. 关注卡片抽屉里的空间页、视频链接在系统浏览器打开，窗口停留在原页面
  3. 设置 → 导出：弹出另存为，保存后提示路径，文件内容正确；点取消无提示
  4. 设置 → 导入：`<input type="file">` 能弹出文件选择并完成预览。**若不能，停下来报告，不要自行改方案**（spec 5.5 的后备方案需要另行规划）
  5. 切换主题后退出再打开，主题保留
  6. 无任务时关窗口直接退出；有任务运行时关窗口弹确认，取消保持、退出则进程结束；Cmd+Q 同样走确认
  7. 窗口开着时再次从 Finder 打开应用，已有窗口回到前面，没有第二个窗口
  8. 设置 → 退出程序：窗口关闭，进程结束（`pgrep -f BiliFollower` 无输出）

- [ ] **Step 4: 提交**

```bash
git add scripts/smoke-test.sh README.md docs/superpowers/specs/2026-12-03-desktop-window-design.md
git commit -m "docs: 更新安装包窗口说明与冒烟测试"
```
