# bili-follower Plan 1：基础与手动整理 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 做出一个可运行的单 jar 应用：扫码登录 B 站、同步关注与分组、以 B 站粉调卡片网格浏览、手动移动/加入/移出分组、维护待取关清单。

**Architecture:** Spring Boot（Kotlin，Servlet + 虚拟线程）在 `127.0.0.1` 提供 `/api/**` 与静态前端；所有 B 站请求经过一个带最小间隔和风控冷却（指数退避）的 `BilibiliGate`；数据存在 `~/.bili-follower/bili-follower.db`（SQLite + JPA + Flyway）。前端为 Vue 3 + Vite + Tailwind + shadcn-vue，构建产物经 node-gradle 打进 jar。

**Tech Stack:** Kotlin, Spring Boot（Web, Data JPA, Validation）, Flyway, SQLite JDBC + hibernate-community-dialects, Vue 3, TypeScript, Vite, Tailwind CSS, shadcn-vue, Vue Router, TanStack Query for Vue, `qrcode`（npm）, Vitest, pnpm, Gradle Kotlin DSL + `com.github.node-gradle.node`。

**Spec:** `docs/superpowers/specs/2026-11-30-bili-follower-design.md`

**后续计划（不在本计划内）：** Plan 2 后台任务（`job` 表、单线程任务队列、SSE、`SYNC_FOLLOWINGS`/`SYNC_FEED`/`FETCH_UPLOADS`/`UNFOLLOW`/`APPLY_GROUPS`、夜间节奏、`caffeinate`、待取关执行、导入导出）；Plan 3 AI 分组建议。

## Global Constraints

- 基础包名 `io.github.lookoutldz.bilifollower`；Spring Boot 分层：`controller` / `service` / `repository` / `entity` / `dto` / `component` / `config` / `exception` / `util`。
- JVM 工具链 25；依赖使用当前稳定且相互兼容的版本，版本集中在 `gradle/libs.versions.toml`。
- 一律使用 `./gradlew`；前端一律使用 `pnpm`。
- 服务只绑定 `127.0.0.1`，端口默认 `8080`（`server.address=127.0.0.1`）。
- 数据目录默认 `~/.bili-follower/`，可用 `bili-follower.data-dir` 覆盖；目录权限 `700`，数据库文件 `600`。
- 所有修改型请求（POST/PUT/PATCH/DELETE）必须带 `X-Bili-Follower: 1`；`Host` 必须为 `localhost:<port>` 或 `127.0.0.1:<port>`；`Origin` 若存在必须同源；不开放 CORS。
- Cookie（`SESSDATA`、`bili_jct`、`DedeUserID`、`buvid3`、`buvid4`）绝不出现在任何 API 响应或日志中。
- 所有 B 站请求必须经过 `BilibiliGate`；前台最小间隔 1 秒。
- 风控判定：`code` 为 `-352` 或 `-412`，或 HTTP 412。冷却 `1h × 2^(n-1)`，封顶 8h；连续第 5 次风控后不再自动恢复（状态 `STOPPED`）；连续成功 50 次请求后计数清零。冷却期间只放行 `nav` 与扫码登录相关请求。
- "移到分组" = 选中的人只属于目标分组，保留特别关注（`-10`）。
- 已注销识别：`uname == "账号已注销"`。
- 视觉：B 站粉调，强调色 `#FB7299`；浅色/深色两套，默认跟随系统。头像 `<img referrerpolicy="no-referrer" loading="lazy">`。
- 前端路由使用 hash 模式。
- 测试绝不访问真实 B 站接口。
- 提交信息使用 Conventional Commits，中文描述。

## Review Focus

1. **登录过期（`-101`）出现在任意接口**：应得到 401 + 错误码 `NOT_LOGGED_IN`，前端跳转登录页，而不是白屏或 500。→ Task 4 / Task 9 加测试。
2. **同步时 B 站已删除的分组或已取关的人**：本地应被删除，而不是残留旧数据。→ Task 6 加测试。
3. **一个人同时在多个自定义分组且是特别关注，执行"移到分组"**：结果为 `{目标, -10}`。→ Task 7 加测试。
4. **签名/昵称为空、`official_verify` 缺失、`face` 为空字符串**：解析不报错，卡片显示占位。→ Task 6 加测试。
5. **冷却期间用户点击任何会请求 B 站的操作**：应得到 429 + 错误码 `RISK_COOLDOWN`（含剩余秒数），前端显示倒计时，而不是挂起或 500。→ Task 3 / Task 4 加测试。

---

### Task 1: 项目骨架与单 jar 构建

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `gradlew` + wrapper
- Create: `src/main/kotlin/io/github/lookoutldz/bilifollower/BiliFollowerApplication.kt`
- Create: `src/main/resources/application.yml`
- Create: `frontend/`（Vite Vue TS 项目，含 Tailwind、shadcn-vue 初始化）
- Test: `src/test/kotlin/io/github/lookoutldz/bilifollower/BiliFollowerApplicationTests.kt`

**Interfaces:**
- Produces: `./gradlew bootJar` → `build/libs/bili-follower.jar`，jar 内 `BOOT-INF/classes/static/index.html` 存在；`pnpm dev` 在 5173 运行并把 `/api` 代理到 `http://127.0.0.1:8080`。

- [ ] **Step 1:** 用 start.spring.io 生成 Kotlin + Gradle Kotlin DSL 项目（依赖：Web、Data JPA、Validation、Flyway），group `io.github.lookoutldz`，artifact `bili-follower`，包名 `io.github.lookoutldz.bilifollower`，Java 25；把版本迁到 `gradle/libs.versions.toml`；加 `org.xerial:sqlite-jdbc`、`org.hibernate.orm:hibernate-community-dialects`、`org.flywaydb:flyway-database-sqlite`（若当前 Flyway 版本需要）。
- [ ] **Step 2:** `application.yml`：`spring.threads.virtual.enabled: true`，`server.address: 127.0.0.1`，`server.port: 8080`，`spring.jpa.open-in-view: false`，`spring.jpa.hibernate.ddl-auto: validate`。
- [ ] **Step 3:** `pnpm create vite frontend --template vue-ts`；按 shadcn-vue 官方文档接入 Tailwind 与 shadcn-vue；`vite.config.ts` 配 `server.proxy['/api'] = 'http://127.0.0.1:8080'`，`base: './'`。
- [ ] **Step 4:** 在 `build.gradle.kts` 应用 `com.github.node-gradle.node`（`download = false`，使用本机 pnpm），注册 `pnpmBuild` 任务（执行 `pnpm install --frozen-lockfile` 与 `pnpm build`，inputs 为 `frontend/src`、`frontend/package.json`、`frontend/pnpm-lock.yaml` 等，outputs 为 `frontend/dist`），并让 `processResources` 依赖它、把 `frontend/dist` 复制到 `static/`。提供 `-PskipFrontend` 开关供后端测试跳过前端构建。
- [ ] **Step 5:** 测试 `contextLoads()`（Task 2 完成前用 `@TestPropertySource` 指向临时数据目录）。
- [ ] **Step 6:** 运行 `./gradlew bootJar && unzip -l build/libs/bili-follower.jar | grep static/index.html`，期望看到该条目。
- [ ] **Step 7:** Commit `chore: 初始化 Spring Boot 与 Vue 项目骨架`

### Task 2: 数据目录、SQLite 与表结构

**Files:**
- Create: `config/AppProperties.kt`, `config/DataDirInitializer.kt`（`EnvironmentPostProcessor` 或在 DataSource 创建前执行）, `config/DataSourceConfig.kt`
- Create: `src/main/resources/db/migration/V1__init.sql`
- Create: `entity/Account.kt`, `entity/Follower.kt`, `entity/FollowGroup.kt`, `entity/FollowerGroup.kt`, `entity/Video.kt`, `entity/PendingUnfollow.kt`, `entity/Setting.kt`
- Create: 对应 `repository/*Repository.kt`
- Test: `config/DataDirInitializerTest.kt`, `repository/SchemaTest.kt`

**Interfaces:**
- Produces: `AppProperties(dataDir: Path, openBrowser: Boolean = true)`，前缀 `bili-follower`；
  `Follower(mid: Long, uname: String, face: String, sign: String, officialDesc: String?, officialType: Int, vipStatus: Int, isMutual: Boolean, followedAt: Instant?, isDeactivated: Boolean, lastUploadAt: Instant?, uploadsCheckedAt: Instant?, syncedAt: Instant)`；
  `FollowGroup(tagId: Long, name: String, count: Int, isSpecial: Boolean)`；`FollowerGroup` 复合主键 `(mid, tagId)`；
  `Video(bvid: String, mid: Long, title: String, cover: String, pubAt: Instant, duration: Int, source: VideoSource)`，`enumeration/VideoSource { FEED, UPLOADS }`；
  `Account(id: Int = 1, mid: Long, uname: String, face: String, cookies: String /* JSON map */)`；
  `PendingUnfollow(mid: Long, addedAt: Instant, note: String?)`；`Setting(key: String, value: String)`；
  `FollowerRepository : JpaRepository<Follower, Long>, JpaSpecificationExecutor<Follower>`；`FollowerGroupRepository.findByMidIn(mids)`, `deleteByMid(mid)`, `deleteByTagId(tagId)`；`VideoRepository.findTop3ByMidOrderByPubAtDesc(mid)` 及批量版本 `findRecentByMids(mids: Collection<Long>, perMid: Int): Map<Long, List<Video>>`（服务层实现即可）。

- [ ] **Step 1:** 写测试 `DataDirInitializerTest.createsDirWith700AndDbWith600()`：在 `@TempDir` 下初始化，断言目录 POSIX 权限 `rwx------`，数据库文件 `rw-------`。
- [ ] **Step 2:** 运行确认失败。
- [ ] **Step 3:** 实现：启动时创建目录并设权限；DataSource URL `jdbc:sqlite:<dataDir>/bili-follower.db`，连接池最大连接 1，`PRAGMA journal_mode=WAL`、`foreign_keys=ON`；首次创建后把 db 文件设为 `600`。
- [ ] **Step 4:** `V1__init.sql` 建上述 7 张表（`follower_group` 外键级联删除，`video(mid, pub_at)` 建索引）；写测试 `SchemaTest.savesAndLoadsEachEntity()`。
- [ ] **Step 5:** `./gradlew test -PskipFrontend` 全部通过。
- [ ] **Step 6:** Commit `feat: 本地数据目录与 SQLite 表结构`

### Task 3: B 站请求闸门（限速 + 风控冷却）

**Files:**
- Create: `component/bilibili/BilibiliGate.kt`, `component/bilibili/GateState.kt`, `exception/RiskCooldownException.kt`, `exception/RiskControlException.kt`
- Test: `component/bilibili/BilibiliGateTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class GateMode { OPEN, COOLDOWN, STOPPED }
  data class GateStatus(val mode: GateMode, val cooldownUntil: Instant?, val consecutiveHits: Int)
  class BilibiliGate(clock: Clock, sleeper: (Duration) -> Unit, props: GateProperties) {
      fun <T> execute(exempt: Boolean = false, block: () -> T): T  // 串行，保证与上次请求间隔 ≥ minInterval；冷却/停止且非 exempt 时抛 RiskCooldownException(remaining: Duration?)
      fun status(): GateStatus
      fun resumeManually()   // STOPPED → OPEN，计数清零
  }
  class RiskControlException(code: Int) : RuntimeException
  ```
  `GateProperties(minInterval = 1s, baseCooldown = 1h, maxCooldown = 8h, maxConsecutiveHits = 5, resetAfterSuccesses = 50)`，前缀 `bili-follower.gate`。
- `block` 抛 `RiskControlException` 时：`consecutiveHits++`；若达到 5 → `STOPPED`；否则 `COOLDOWN` 至 `now + min(base × 2^(hits-1), max)`，并重新抛出。冷却到期后首次调用自动回到 `OPEN`。成功 50 次连续请求后 `consecutiveHits = 0`。状态仅存内存（Plan 2 再持久化）。

- [ ] **Step 1:** 写测试（可控 `Clock` 与记录型 `sleeper`）：
  - `enforcesMinIntervalBetweenCalls()`：两次连续调用，第二次前 sleeper 收到约 1s。
  - `firstRiskHitCoolsDownOneHour()`：`status().cooldownUntil == now + 1h`，冷却中非 exempt 调用抛 `RiskCooldownException`，exempt 调用正常执行。
  - `backoffDoublesAndCaps()`：连续 4 次风控冷却分别为 1h、2h、4h、8h。
  - `fifthHitStops()`：第 5 次后 `mode == STOPPED`，时间推进 100h 仍抛异常；`resumeManually()` 后恢复。
  - `cooldownExpiryReopens()`：推进到 `cooldownUntil` 之后调用成功且 `mode == OPEN`。
  - `fiftySuccessesResetCounter()`。
- [ ] **Step 2:** 运行确认失败。
- [ ] **Step 3:** 实现（用 `ReentrantLock` 串行化；不要用 `synchronized` 以免钉住虚拟线程）。
- [ ] **Step 4:** 测试通过。
- [ ] **Step 5:** Commit `feat: B 站请求闸门与风控指数退避`

### Task 4: B 站客户端基础、错误映射与全局异常处理

**Files:**
- Create: `component/bilibili/BilibiliHttp.kt`（封装 `RestClient`）, `component/bilibili/CredentialStore.kt`, `component/bilibili/WbiSigner.kt`, `component/bilibili/BiliResponse.kt`
- Create: `exception/NotLoggedInException.kt`, `exception/BilibiliApiException.kt`, `exception/GlobalExceptionHandler.kt`, `dto/ErrorResponse.kt`
- Test: `component/bilibili/BilibiliHttpTest.kt`, `component/bilibili/WbiSignerTest.kt`, `exception/GlobalExceptionHandlerTest.kt`

**Interfaces:**
- Consumes: `BilibiliGate.execute`
- Produces:
  ```kotlin
  data class BiliResponse<T>(val code: Int, val message: String, val data: T?)
  class BilibiliHttp(restClientBuilder, gate: BilibiliGate, credentials: CredentialStore) {
      fun <T> get(url: String, params: Map<String, Any?>, type: ParameterizedTypeReference<BiliResponse<T>>, exempt: Boolean = false, wbi: Boolean = false): T
      fun <T> postForm(url: String, form: Map<String, Any?>, type: ParameterizedTypeReference<BiliResponse<T>>): T   // 自动附加 csrf=bili_jct
  }
  interface CredentialStore { fun cookies(): Map<String, String>; fun save(cookies: Map<String, String>); fun clear(); fun csrf(): String? }
  object WbiSigner { fun mixinKey(imgKey: String, subKey: String): String; fun sign(params: Map<String, Any?>, mixinKey: String, wts: Long): Map<String, String> }
  data class ErrorResponse(val code: String, val message: String, val retryAfterSeconds: Long? = null)
  ```
- 映射：`code == 0` → 返回 `data`；`-101` → `NotLoggedInException`；`-352`/`-412`/HTTP 412 → `RiskControlException`（在 gate 的 block 内抛出）；其他非 0 → `BilibiliApiException(code, message)`。
- `GlobalExceptionHandler`：`NotLoggedInException` → 401 `NOT_LOGGED_IN`；`RiskCooldownException` → 429 `RISK_COOLDOWN` + `retryAfterSeconds`；`RiskControlException` → 429 `RISK_CONTROL`；`BilibiliApiException` → 502 `BILIBILI_ERROR`（message 为 B 站 message）；校验失败 → 400 `VALIDATION_FAILED`；其他 → 500 `INTERNAL_ERROR`（不带堆栈和内部信息）。
- 固定请求头：UA 使用一个近期桌面 Chrome 字符串，`Referer: https://www.bilibili.com/`；Cookie 头由 `CredentialStore.cookies()` 拼出。日志不得打印 Cookie 头。

- [ ] **Step 1:** 写测试 `WbiSignerTest`：用 bilibili-API-collect `docs/misc/sign/wbi.md` 中的示例（img_key `7cd084941338484aae1ad9425b84077c`、sub_key `4932caff0ff746eab6f01bf08b70ac45`、参数 `foo=114, bar=514, zab=1919810`、`wts=1702204169`）断言 `mixinKey == "ea1db124af3c7062474693fa704f4ff8"`、`w_rid == "8f6f2b5b3d485fe1886cec6a0be8c5d4"`；实现前先对照该文档核实这些值，若不同以文档为准。另测值中的 `!'()*` 被过滤、参数按 key 排序。
- [ ] **Step 2:** 写测试 `BilibiliHttpTest`（`MockRestServiceServer`）：`code 0` 返回 data；`-101` 抛 `NotLoggedInException`；`-352` 与 HTTP 412 均抛 `RiskControlException` 且 gate 进入 COOLDOWN；`postForm` 表单中含 `csrf`；请求头含 Referer 且 Cookie 头来自 store。
- [ ] **Step 3:** 写测试 `GlobalExceptionHandlerTest`：上述各异常对应的状态码与 `code` 字段；`RISK_COOLDOWN` 含 `retryAfterSeconds`。
- [ ] **Step 4:** 运行确认失败；实现；运行通过。`CredentialStore` 的实现 `AccountCredentialStore` 读写 `account.cookies`。
- [ ] **Step 5:** Commit `feat: B 站客户端基础、WBI 签名与统一错误处理`

### Task 5: 本地访问防护过滤器

**Files:**
- Create: `config/LocalAccessFilter.kt`, `config/WebConfig.kt`
- Test: `config/LocalAccessFilterTest.kt`

**Interfaces:**
- Produces: 作用于 `/api/**` 的 `OncePerRequestFilter`：
  - `Host` 不是 `localhost:<port>` / `127.0.0.1:<port>` → 403 `FORBIDDEN_HOST`；
  - 修改型方法缺 `X-Bili-Follower: 1` → 403 `MISSING_CLIENT_HEADER`；
  - `Origin` 存在且不等于 `http://localhost:<port>` / `http://127.0.0.1:<port>` → 403 `FORBIDDEN_ORIGIN`；
  - 开发模式额外允许 `Origin`/`Host` 为 `localhost:5173`（仅当 `bili-follower.dev-origins` 配置时）。
- 不注册任何 CORS 映射。

- [ ] **Step 1:** 写测试（MockMvc，对一个测试用 POST 端点）：合法请求 200；`Host: evil.com:8080` 403；缺头 403；`Origin: https://evil.com` 403；GET 不带头 200；响应体 `code` 正确。
- [ ] **Step 2:** 失败 → 实现 → 通过。
- [ ] **Step 3:** Commit `feat: 本地接口 Host/Origin/请求头防护`

### Task 6: 扫码登录、账号与关注/分组同步

**Files:**
- Create: `component/bilibili/BilibiliAuthApi.kt`, `component/bilibili/BilibiliRelationApi.kt`, `component/bilibili/dto/*`（B 站响应模型）
- Create: `service/AuthService.kt`, `service/SyncService.kt`
- Create: `controller/AuthController.kt`, `controller/SyncController.kt`, `dto/QrCodeResponse.kt`, `dto/QrStatusResponse.kt`, `dto/MeResponse.kt`, `dto/SyncResultResponse.kt`
- Test: `service/AuthServiceTest.kt`, `service/SyncServiceTest.kt`, `controller/AuthControllerTest.kt`
- Test fixtures: `src/test/resources/bilibili/*.json`（依 bilibili-API-collect 文档构造的样例：qrcode generate/poll、nav、spi、tags、followings 两页）

**Interfaces:**
- Consumes: `BilibiliHttp`, `CredentialStore`, repositories
- Produces:
  ```kotlin
  enum class QrState { WAITING, SCANNED, EXPIRED, CONFIRMED }
  class AuthService { fun createQr(): QrCodeResponse /* (url, key) */; fun poll(key: String): QrStatusResponse /* (state) */; fun me(): MeResponse? ; fun logout() }
  class SyncService { fun syncFollowings(): SyncResultResponse /* (followers: Int, groups: Int, removed: Int) */ }
  class BilibiliRelationApi { fun tags(): List<BiliTag>; fun followings(vmid: Long, pn: Int, ps: Int = 50): List<BiliFollowing>
      fun createTag(name: String): Long; fun renameTag(tagId: Long, name: String); fun deleteTag(tagId: Long)
      fun setUserTags(fids: List<Long>, tagIds: List<Long>)   // tags/addUsers
      fun copyUsers(fids: List<Long>, tagIds: List<Long>) }
  ```
- 端点：`POST /api/auth/qrcode`、`GET /api/auth/qrcode/{key}`、`GET /api/auth/me`（未登录 401）、`POST /api/auth/logout`、`POST /api/sync/followings`（Plan 1 同步执行；Plan 2 改为任务）。
- 登录：poll 返回 `code 0` 时从 `Set-Cookie` 取 `SESSDATA`、`bili_jct`、`DedeUserID` 等；随后调用 `/x/frontend/finger/spi` 取 `buvid3`/`buvid4` 并一并保存；再调 `nav` 写入 `account`。登录与 poll 请求走 `exempt = true`。
- 同步：`tags()` 覆盖 `follow_group`（`0` 与 `-10` 标记 `isSpecial`）；分页拉 `followings` 直到返回条数 < 50；upsert `follower`（`attribute == 6` → `isMutual`；`mtime` → `followedAt`；`uname == "账号已注销"` → `isDeactivated`）；`follower_group` 按每条记录的 `tag` 字段重建（`tag` 为 null/空 → 不建关系，即属于默认分组）；删除本地有而远端没有的 follower 与 group；全部在一个事务内落库（网络请求在事务外完成）。

- [ ] **Step 1:** 写 `AuthServiceTest`：poll 依次返回 86101/86090/0 时状态为 WAITING/SCANNED/CONFIRMED，CONFIRMED 后 store 中含 `SESSDATA`、`bili_jct`、`buvid3`，`account.mid` 来自 nav；86038 → EXPIRED。
- [ ] **Step 2:** 写 `SyncServiceTest`：两页样例共 60 人、3 个分组 → 数量正确；某人 `tag = [12, -10]` 时有两条关系；本地预置一个远端不存在的 follower 和 group → 被删除，`removed == 1`；`sign`/`official_verify` 缺失、`face` 为空字符串的条目可解析；"账号已注销"被标记。
- [ ] **Step 3:** 写 `AuthControllerTest`：`/api/auth/me` 未登录 401 `NOT_LOGGED_IN`；响应 JSON 中不含 `SESSDATA`/`bili_jct` 字符串。
- [ ] **Step 4:** 失败 → 实现 → 通过。
- [ ] **Step 5:** Commit `feat: 扫码登录与关注、分组同步`

### Task 7: 分组管理与"移到/加入/移出分组"

**Files:**
- Create: `service/GroupService.kt`, `controller/GroupController.kt`, `dto/GroupResponse.kt`, `dto/GroupNameRequest.kt`, `dto/MidsRequest.kt`, `dto/GroupMembersResult.kt`
- Test: `service/GroupServiceTest.kt`, `controller/GroupControllerTest.kt`

**Interfaces:**
- Consumes: `BilibiliRelationApi`, `FollowGroupRepository`, `FollowerGroupRepository`
- Produces:
  ```kotlin
  class GroupService {
      fun list(): List<GroupResponse>                       // 含虚拟项计数：all, ungrouped, deactivated, pending
      fun create(name: String): GroupResponse; fun rename(tagId: Long, name: String): GroupResponse; fun delete(tagId: Long)
      fun move(targetTagId: Long, mids: List<Long>): GroupMembersResult
      fun add(targetTagId: Long, mids: List<Long>): GroupMembersResult
      fun remove(tagId: Long, mids: List<Long>): GroupMembersResult
  }
  data class GroupMembersResult(val succeeded: List<Long>, val failed: List<Long>, val error: ErrorResponse?)
  enum class GroupKind { ALL, UNGROUPED, CUSTOM, SPECIAL_FOLLOW, DEACTIVATED, PENDING }
  data class GroupResponse(val kind: GroupKind, val tagId: Long?, val name: String, val count: Int)   // 特别关注 tagId = -10；虚拟项 tagId = null
  ```
- 前端点"特别关注"时用 `scope=GROUP&tagId=-10` 查询。
- 端点：`GET /api/groups`、`POST /api/groups`、`PATCH /api/groups/{tagId}`、`DELETE /api/groups/{tagId}`、`POST /api/groups/{tagId}/members:move`、`:add`、`:remove`（请求体 `MidsRequest(mids: List<Long>)`，`@Size(min = 1, max = 500)`）。
- 组名校验：非空、去首尾空格后 1–16 字符。特殊分组（`0`、`-10`）不可重命名/删除/作为 move 目标（-10 可作为 add 目标）→ 400 `VALIDATION_FAILED`。
- `move` 语义：对每个 mid，目标集合 = `{target} ∪ ({-10} ∩ 当前分组)`；按目标集合分组后对每组调用一次 `setUserTags`。`add` 用 `copyUsers`。`remove`：目标集合 = 当前分组 − `{tagId}`，同样按集合分组调用 `setUserTags`（空集合传 `0`）。成功后同步更新本地 `follower_group`，**失败或抛风控异常时不改本地**，已成功的批次保留并在 `succeeded` 返回。
- **注意：** `setUserTags` 对特别关注的真实影响需按 Task 10 Step 2 与用户一起验证；若验证结果显示 `addUsers` 不会动 `-10`，可去掉显式附加 `-10`，但测试中的结果断言不变。

- [ ] **Step 1:** 写 `GroupServiceTest`（mock `BilibiliRelationApi`）：
  - `moveKeepsSpecialFollow()`：A 在 `{12, 13, -10}`，B 在 `{12}`，move 到 14 → 调用 `setUserTags([A], [14, -10])` 与 `setUserTags([B], [14])`，本地 A=`{14,-10}`、B=`{14}`。
  - `addKeepsExisting()`：A 在 `{12}` add 到 14 → `copyUsers([A],[14])`，本地 `{12,14}`。
  - `removeToDefault()`：A 在 `{12}` remove 12 → `setUserTags([A],[0])`，本地无关系。
  - `partialFailureKeepsLocalConsistent()`：第二批抛 `RiskControlException` → 第一批本地已更新、第二批未改，`failed` 含第二批 mid，`error.code == "RISK_CONTROL"`。
  - `rejectsSpecialGroupOps()`、`rejectsBadNames()`（空、17 字符）。
- [ ] **Step 2:** 写 `GroupControllerTest`：缺 `X-Bili-Follower` 403；`mids` 为空 400。
- [ ] **Step 3:** 失败 → 实现 → 通过。
- [ ] **Step 4:** Commit `feat: 分组管理与移动/加入/移出分组`

### Task 8: 关注列表查询与待取关清单

**Files:**
- Create: `service/FollowerQueryService.kt`, `service/PendingUnfollowService.kt`
- Create: `controller/FollowerController.kt`, `controller/PendingUnfollowController.kt`
- Create: `dto/FollowerQuery.kt`, `dto/FollowerCardResponse.kt`, `dto/VideoBrief.kt`, `dto/PageResponse.kt`, `enumeration/FollowerScope.kt`, `enumeration/FollowerSort.kt`
- Test: `service/FollowerQueryServiceTest.kt`, `service/PendingUnfollowServiceTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class FollowerScope { ALL, UNGROUPED, GROUP, DEACTIVATED, PENDING }
  enum class FollowerSort { FOLLOWED_DESC, FOLLOWED_ASC, LAST_UPLOAD_DESC, NAME_ASC }
  data class FollowerQuery(val scope: FollowerScope = ALL, val tagId: Long? = null, val q: String? = null,
      val mutual: Boolean? = null, val verified: Boolean? = null, val inactiveMonths: Int? = null,
      val sort: FollowerSort = FOLLOWED_DESC, val page: Int = 1, val size: Int = 100)   // size ≤ 200, page 从 1 开始
  data class VideoBrief(val bvid: String, val title: String, val cover: String, val pubAt: Instant)
  data class FollowerCardResponse(val mid: Long, val uname: String, val face: String, val sign: String,
      val officialDesc: String?, val isMutual: Boolean, val isDeactivated: Boolean, val isSpecial: Boolean,
      val isPending: Boolean, val followedAt: Instant?, val lastUploadAt: Instant?, val tagIds: List<Long>, val recentVideos: List<VideoBrief>)
  data class PageResponse<T>(val items: List<T>, val page: Int, val size: Int, val total: Long)
  class PendingUnfollowService { fun list(): List<FollowerCardResponse>; fun add(mids: List<Long>); fun remove(mids: List<Long>) }
  ```
- 端点：`GET /api/followers`（参数即 `FollowerQuery`）、`GET /api/followers/{mid}`（同卡片，`recentVideos` 最多 10 条）、`GET /api/pending-unfollows`、`POST /api/pending-unfollows`、`DELETE /api/pending-unfollows`（请求体 `MidsRequest`）。
- `UNGROUPED` = 没有任何非特殊分组关系（只在特别关注里也算未分组）。`q` 匹配昵称或签名（不区分大小写）。`inactiveMonths = n`：只返回 `lastUploadAt != null && lastUploadAt < now - n 个月` 的人（未知不计入）。`LAST_UPLOAD_DESC` 时 `lastUploadAt` 为 null 的排最后。`recentVideos` 每人最多 3 条，一次批量查询，避免 N+1。

- [ ] **Step 1:** 写 `FollowerQueryServiceTest`：各 scope 计数正确；`q` 命中签名；`inactiveMonths=6` 排除 `lastUploadAt == null`；`LAST_UPLOAD_DESC` null 在后；`size=500` → 400；`recentVideos` 只取最新 3 条；`isPending` 正确。
- [ ] **Step 2:** 写 `PendingUnfollowServiceTest`：重复 add 不重复；remove 不存在的 mid 不报错；add 不存在的 follower → 400。
- [ ] **Step 3:** 失败 → 实现 → 通过。
- [ ] **Step 4:** Commit `feat: 关注列表筛选查询与待取关清单`

### Task 9: 前端外壳：主题、API 客户端、登录页、设置页

**Files:**
- Create: `frontend/src/styles/theme.css`（CSS 变量，浅色/深色）, `frontend/src/lib/api.ts`, `frontend/src/lib/queryClient.ts`, `frontend/src/router.ts`
- Create: `frontend/src/layouts/AppLayout.vue`, `frontend/src/pages/LoginPage.vue`, `frontend/src/pages/SettingsPage.vue`, `frontend/src/composables/useTheme.ts`, `frontend/src/components/RiskBanner.vue`
- Test: `frontend/src/lib/api.test.ts`

**Interfaces:**
- Produces:
  ```ts
  export class ApiError extends Error { status: number; code: string; retryAfterSeconds?: number }
  export async function api<T>(path: string, init?: { method?: string; body?: unknown; query?: Record<string, unknown> }): Promise<T>
  // 自动加 X-Bili-Follower: 1；非 2xx 解析 ErrorResponse 抛 ApiError；401 NOT_LOGGED_IN 时 router.push('/login')
  export function useTheme(): { mode: Ref<'system' | 'light' | 'dark'>; setMode(m): void }   // 持久化到 localStorage
  ```
- 路由（hash）：`/` 整理页（Task 10）、`/pending` 待取关、`/settings`、`/login`。
- 主题：强调色 `--primary: #FB7299`；浅色背景近白 `#FBFBFC`、卡片 `#FFFFFF`、边框 `#F0F0F2`、次要文字 `#9499A0`；深色背景 `#17181A`、卡片 `#1F2023`、边框 `#2B2D31`，强调色不变。shadcn-vue 的 CSS 变量映射到这些值。
- 登录页：调 `POST /api/auth/qrcode`，用 `qrcode` 库渲染；每 2 秒轮询；状态文案：等待扫码 / 已扫码，请在手机上确认 / 二维码已过期（按钮"刷新"）；CONFIRMED 后调 `POST /api/sync/followings`（显示"正在同步关注列表…"）再跳转 `/`。
- 设置页（本计划只含）：账号卡片（头像、昵称、退出登录二次确认）、主题切换。
- `RiskBanner`：任一请求得到 `RISK_COOLDOWN`/`RISK_CONTROL` 时在顶部显示粉色提示条和倒计时（`retryAfterSeconds`）。

- [ ] **Step 1:** 写 `api.test.ts`（Vitest + mock fetch）：POST 带 `X-Bili-Follower: 1`；429 体 → `ApiError.code == 'RISK_COOLDOWN'` 且 `retryAfterSeconds` 透传；401 → 调用 router.push('/login')。
- [ ] **Step 2:** 失败 → 实现 → `pnpm test` 通过。
- [ ] **Step 3:** 实现页面与布局（左侧窄导航：整理 / 待取关 / 设置）；`pnpm build` 通过、`pnpm vue-tsc --noEmit` 无错误。
- [ ] **Step 4:** Commit `feat(frontend): 主题、API 客户端、登录与设置页`

### Task 10: 整理页（分组侧栏 + 卡片网格 + 多选操作）

**Files:**
- Create: `frontend/src/pages/OrganizePage.vue`, `frontend/src/components/GroupSidebar.vue`, `frontend/src/components/FollowerCard.vue`, `frontend/src/components/FollowerGrid.vue`, `frontend/src/components/SelectionBar.vue`, `frontend/src/components/FollowerDrawer.vue`, `frontend/src/components/GroupDialogs.vue`, `frontend/src/composables/useSelection.ts`, `frontend/src/composables/useFollowerFilters.ts`, `frontend/src/pages/PendingPage.vue`
- Test: `frontend/src/composables/useSelection.test.ts`, `frontend/src/composables/useFollowerFilters.test.ts`

**Interfaces:**
- Consumes: `api()`，后端 `/api/groups*`、`/api/followers*`、`/api/pending-unfollows`
- Produces:
  ```ts
  export function useSelection(): { selected: Ref<Set<number>>; toggle(mid: number, opts?: { shift?: boolean; orderedMids?: number[] }): void; selectAll(mids: number[]): void; clear(): void; count: ComputedRef<number> }
  export function useFollowerFilters(): { query: Ref<FollowerQuery>; setScope(scope, tagId?): void; reset(): void }   // 切换 scope 时 page 归 1，不清空其他筛选
  ```
- 侧栏：全部、未分组、各自定义分组、特别关注、已注销（红色）、待取关，计数来自 `GET /api/groups`；"＋ 新建分组"；自定义分组右键/菜单：重命名、删除（确认文案说明"组内的人会回到默认分组，不会取关"）。卡片可拖到侧栏分组上（拖动时若卡片已选中则拖动全部已选）= move。
- 网格：虚拟滚动 + 分页加载（`size=100`），列数随宽度自适应；顶部搜索（300ms 防抖）、筛选（互关、认证、N 个月没更新）、排序。加载中骨架卡片、空状态（"这个分组还没有人"）、错误状态（重试按钮）。
- 卡片：头像（无头像用首字母色块）、昵称、标记（互关 / 认证 / 已注销 / 特别关注 / 待取关）、两行签名、最近 3 个视频封面（`referrerpolicy="no-referrer"`）和标题、"关注于 yyyy-MM-dd"、"最后更新：x 天前 / 未知"。点击勾选框多选，shift 连选；点击卡片主体打开抽屉。
- 底部操作栏（有选中时出现）：已选 N 人 · 移到分组 ▾ · 加入分组 ▾ · 移出当前分组（仅在查看自定义分组时）· 加入待取关 · 取消选择。操作后显示结果 toast：全部成功 / 部分失败（列出失败人数与原因，`RISK_*` 时提示冷却）。
- 抽屉：大头像、完整签名、认证、所在分组、最多 10 个视频、"在 B 站打开"链接（`https://space.bilibili.com/{mid}`，新标签页）。Plan 2 会加"刷新投稿"按钮。
- 待取关页：卡片列表、移出清单；"执行取关"按钮在 Plan 2 实现，本计划显示为禁用并提示"后续版本提供"。

- [ ] **Step 1:** 写 `useSelection.test.ts`：toggle 增删；shift 连选按 `orderedMids` 选中区间；`selectAll`/`clear`。
- [ ] **Step 2:** 写 `useFollowerFilters.test.ts`：`setScope` 重置 page 为 1 且保留 `q`；`reset` 回默认。
- [ ] **Step 3:** 失败 → 实现 composables → 通过。
- [ ] **Step 4:** 实现组件与页面；`pnpm build`、`pnpm vue-tsc --noEmit`、`pnpm test` 均通过。
- [ ] **Step 5:** Commit `feat(frontend): 整理页与待取关页`

### Task 11: 打包、启动体验与真实账号验证

**Files:**
- Create: `component/BrowserOpener.kt`（`ApplicationReadyEvent` 时若 `openBrowser` 为 true 则用 macOS `open` / `Desktop.browse` 打开 `http://localhost:<port>/`）
- Create: `README.md`（构建、运行、开发模式、数据目录、安全说明）
- Modify: `AGENTS.md`（补充常用命令）

**Interfaces:**
- Consumes: 全部前序任务

- [ ] **Step 1:** 实现 `BrowserOpener`（失败只记 warn 日志，不影响启动）；`./gradlew test` 全量通过。
- [ ] **Step 2:** `./gradlew bootJar`，`java -jar build/libs/bili-follower.jar`：浏览器自动打开、显示登录页；`curl -s -o /dev/null -w '%{http_code}' -X POST http://127.0.0.1:8080/api/auth/logout` 返回 403（缺请求头）。
- [ ] **Step 3（需用户在场）：** 用户扫码登录 → 自动同步 → 整理页显示约 561 人、分组计数正确、头像和封面占位正常显示；检查 `~/.bili-follower` 权限为 `700`/`600`；检查日志中无 `SESSDATA`。
- [ ] **Step 4（需用户同意后执行，只操作 1 人）：** 验证设计文档第 7 节第 1 项：让用户挑一个在特别关注里的 UP 主，用界面"移到分组"到一个测试分组，再在 B 站网页确认特别关注仍在；随后移回原分组并删除测试分组。把结论写进设计文档第 7 节，必要时调整 `GroupService.move` 的调用方式。
- [ ] **Step 5:** Commit `feat: 启动自动打开浏览器与使用说明`
