# bili-follower Plan 2：后台任务 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在 Plan 1 的基础上加入后台任务系统：用慢速、可暂停、可断点续跑、遇风控自动冷却续跑的任务队列，完成"获取最近视频"、"执行取关"、"导入并关注"，并提供任务页、设置页、导入导出和风控恢复。

**Architecture:** 一个单线程 `JobRunner` 按步骤（每步最多一次 B 站请求 + 一个短事务）推进 `job` 表里的任务；每步之间按节奏随机等待；风控冷却由 `BilibiliGate` 决定，任务在冷却中挂起、冷却结束自动继续、连续 5 次停止。闸门状态持久化到 `setting`，重启不再清空冷却。任务和闸门的变化通过 SSE 推给前端（前端用 fetch 流读取，因为所有接口都要求自定义请求头，`EventSource` 加不了头）。

**Tech Stack:** 同 Plan 1（Kotlin, Spring Boot 4.2, SQLite/JPA/Flyway, Vue 3, TanStack Query, shadcn-vue, Vitest），新增 Spring `SseEmitter`。

**Spec:** `docs/superpowers/specs/2026-11-30-bili-follower-design.md`

**Plan 1 现状（实现者需要知道的事实）：**
- 所有 B 站请求经 `component/bilibili/BilibiliHttp`（`get`/`postForm`/`postFormAction`/`getCapturingCookies`）进入 `BilibiliGate.execute(exempt) { }`；风控抛 `RiskControlException`，闸门冷却/停止时抛 `RiskCooldownException(remaining: Duration?)`（`null` = STOPPED）；传输错误抛 `BilibiliApiException`。
- 闸门参数来自 `config/GateProperties`（`bili-follower.gate.*`），状态只在内存。
- `WbiKeyProvider` 目前只有抛异常的占位实现 `UnavailableWbiKeyProvider`；`WbiSigner` 已实现并有测试。
- SQLite 连接池大小为 1：**任何事务里都不能发网络请求**（沿用 `SyncPersister`/`GroupPersister` 的"先网络、后短事务"模式）。
- 每个控制器请求都必须带 `X-Bili-Follower: 1`（`ClientHeaderInterceptor`）；`LocalAccessFilter` 校验 Host/Origin/Sec-Fetch-Site。
- 错误响应统一由 `exception/ErrorResponses` 生成（`code`、中文 `message`、`retryAfterSeconds`）；业务校验抛 `BadRequestException`（400 `VALIDATION_FAILED`）。
- `POST /api/sync/followings` 保持同步执行（约 13 个请求），**本计划不把它改成任务**（Ruling P2-1，见下）。

## Global Constraints

- 基础包名 `io.github.lookoutldz.bilifollower`；Spring Boot 分层；Kotlin 规则：无文档化不变式不用 `!!`、优先 `val`、一个文件一个顶层类、构造器注入。
- Vue：只用 `<script setup>` 组合式 API；派生状态用 computed，watcher 只用于副作用；不得在模块顶层使用 `api`/`ApiError`/`httpsUrl`（api.ts ↔ router.ts 循环引用）。
- 一律 `./gradlew`、`pnpm`；测试绝不访问真实 B 站接口；提交信息 Conventional Commits，中文描述。
- 所有 B 站请求经过 `BilibiliGate`；事务内不发网络请求。
- 任务状态（`JobStatus`）：`QUEUED`、`RUNNING`、`PAUSED`、`COOLDOWN`、`STOPPED_RISK`、`DONE`、`FAILED`、`CANCELLED`。同一时间最多一个任务处于 `RUNNING` 或 `COOLDOWN`。
- 任务类型（`JobType`）：`SYNC_FEED`、`FETCH_UPLOADS`、`UNFOLLOW`、`FOLLOW_IMPORT`。（`APPLY_GROUPS` 留给 Plan 3。）
- 节奏（`Pace`）：`NORMAL` 随机 3–8 秒，`NIGHT` 随机 30–90 秒（步与步之间的等待，叠加在闸门 1 秒最小间隔之上）。默认 `NORMAL`。
- 风控：冷却 `base × 2^(n-1)`，默认 base 1h、封顶 8h，连续第 5 次停止，连续 50 次成功清零——数值改为可在设置中修改，默认值不变。冷却结束任务**自动继续**；`STOPPED_RISK` 需要用户在界面上点"恢复"。
- 关系写入（取关、关注）每个任务最多 `relationWriteCap` 人，默认 100；超出部分留在清单里。
- 动态回溯天数 `feedLookbackDays` 默认 180；每个 UP 主只保留最近 5 条视频。
- 活跃度：`lastUploadAt` 未知时显示"未知"，不算不活跃；只有确认"某时间点之后没有投稿"才计入"N 个月没更新"。
- 任务运行或冷却等待期间，在 macOS 上保持 `caffeinate -i -w <pid>`。
- 文案中文。

## Review Focus

1. **取关任务运行中，用户把某人移出了待取关清单**：该人应被跳过（不取关），而不是按任务开始时的名单照取不误。→ Task 7 加测试。
2. **用户已在 B 站网页上手动取关了清单里的某人**：B 站返回"未关注"类错误，应视为完成并清理本地记录，而不是计为失败反复重试。→ Task 7 加测试。
3. **任务进行中应用被关闭或崩溃**：重启后任务从断点继续（RUNNING → QUEUED，cursor 保留），冷却中的任务仍在冷却。→ Task 3 加测试。
4. **任务进行中登录失效（-101）**：任务停在 FAILED 并提示重新登录，而不是循环重试。→ Task 3 加测试。
5. **SSE 连接断开（休眠唤醒、后端重启）**：前端自动重连并恢复任务/风控状态显示，而不是停在旧状态。→ Task 9：重连时重新拉取 `GET /api/jobs` 与 `GET /api/gate`，加测试（`connectEvents` 在流结束后调用重连并触发一次全量刷新回调）。

## Rulings（本计划内已定）

- **P2-1** 同步关注（`POST /api/sync/followings`）保持同步执行，不做成任务：只有十几个请求，按钮里等几秒即可；改成任务会让登录后的首次同步流程变复杂。代价：同步时页面要等；若以后关注数很大再改。
- **P2-2** SSE 用一个通用端点 `GET /api/events`，事件类型 `job` 和 `gate`；前端用 `fetch` + `ReadableStream` 读取（带 `X-Bili-Follower` 头），断线 3 秒后重连。
- **P2-3** "最后更新"的确认信息存成 `follower.quiet_since`（可空时间戳）：含义是"确认从该时间点到检查时刻没有投稿"。动态流完整回溯到截止时间后，未出现的人 `quiet_since = 截止时间`（若比已有值更早则保留更早的）；投稿接口查到 0 个视频时 `quiet_since = 账号可见的最早时间`（取 `followed_at`，为空则用 Unix 纪元）。
- **P2-4** 动态流和投稿接口的具体字段以 bilibili-API-collect 文档为准构造测试样例；Task 12 用真实账号小规模验证后再放开批量。

---

### Task 1: V2 表结构与任务实体

**Files:**
- Create: `src/main/resources/db/migration/V2__jobs.sql`
- Create: `entity/Job.kt`, `enumeration/JobType.kt`, `enumeration/JobStatus.kt`, `enumeration/Pace.kt`, `repository/JobRepository.kt`
- Modify: `entity/Follower.kt`（加 `quietSince: Instant?`）
- Test: `repository/JobSchemaTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class JobType { SYNC_FEED, FETCH_UPLOADS, UNFOLLOW, FOLLOW_IMPORT }
  enum class JobStatus { QUEUED, RUNNING, PAUSED, COOLDOWN, STOPPED_RISK, DONE, FAILED, CANCELLED; val isActive get() = this == RUNNING || this == COOLDOWN; val isTerminal get() = this == DONE || this == FAILED || this == CANCELLED }
  enum class Pace { NORMAL, NIGHT }
  class Job(var id: Long?, val type: JobType, var status: JobStatus, val pace: Pace,
            val params: String /* JSON */, var cursor: String? /* JSON */, var total: Int?, var done: Int, var failed: Int,
            var message: String?, val createdAt: Instant, var startedAt: Instant?, var finishedAt: Instant?, var updatedAt: Instant)
  interface JobRepository : JpaRepository<Job, Long> {
      fun findFirstByStatusOrderByCreatedAtAsc(status: JobStatus): Job?
      fun findByStatusIn(statuses: Collection<JobStatus>): List<Job>
      fun findTop50ByOrderByCreatedAtDesc(): List<Job>
  }
  ```
- SQL：`job(id INTEGER PRIMARY KEY AUTOINCREMENT, type VARCHAR(32) NOT NULL, status VARCHAR(16) NOT NULL, pace VARCHAR(8) NOT NULL, params TEXT NOT NULL, cursor TEXT, total INTEGER, done INTEGER NOT NULL, failed INTEGER NOT NULL, message TEXT, created_at TIMESTAMP NOT NULL, started_at TIMESTAMP, finished_at TIMESTAMP, updated_at TIMESTAMP NOT NULL)`；索引 `(status, created_at)`；`ALTER TABLE follower ADD COLUMN quiet_since TIMESTAMP`。

- [ ] **Step 1:** 写 `JobSchemaTest`：保存并读回一个 Job（枚举按字符串存储）；`findFirstByStatusOrderByCreatedAtAsc(QUEUED)` 返回最早的；`Follower.quietSince` 可存取 null 与时间值。
- [ ] **Step 2:** 运行确认失败 → 实现 → `./gradlew test -PskipFrontend` 通过。
- [ ] **Step 3:** Commit `feat: 任务表与活跃度字段`

### Task 2: 设置服务与闸门持久化、恢复接口

**Files:**
- Create: `service/SettingsService.kt`, `dto/AppSettings.kt`, `controller/SettingsController.kt`
- Create: `component/bilibili/GateStateStore.kt`, `dto/GateStatusResponse.kt`, `controller/GateController.kt`
- Modify: `component/bilibili/BilibiliGate.kt`, `config/GateConfig.kt`
- Test: `service/SettingsServiceTest.kt`, `component/bilibili/BilibiliGatePersistenceTest.kt`, `controller/GateControllerTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  data class AppSettings(
      val normalPaceMinSeconds: Int = 3, val normalPaceMaxSeconds: Int = 8,
      val nightPaceMinSeconds: Int = 30, val nightPaceMaxSeconds: Int = 90,
      val feedLookbackDays: Int = 180, val relationWriteCap: Int = 100,
      val cooldownBaseMinutes: Int = 60, val cooldownMaxMinutes: Int = 480, val maxConsecutiveHits: Int = 5)
  class SettingsService { fun get(): AppSettings; fun update(s: AppSettings): AppSettings }   // 存 setting 表 key "app_settings"（JSON）
  data class GateStatusResponse(val mode: GateMode, val cooldownUntil: Instant?, val retryAfterSeconds: Long?, val consecutiveHits: Int)
  ```
- 端点：`GET /api/settings`、`PUT /api/settings`（校验：各值 ≥ 1；min ≤ max；`feedLookbackDays` 1–730；`relationWriteCap` 1–500；`cooldownBaseMinutes` ≤ `cooldownMaxMinutes`；违规 → 400 `VALIDATION_FAILED` 中文消息）；`GET /api/gate`；`POST /api/gate:resume`（只在 `STOPPED` 时生效，否则 400"当前不需要恢复"；调用 `resumeManually()`）。
- 闸门改造：
  - 冷却参数改为每次计算时从一个 `() -> GateTuning(baseCooldown, maxCooldown, maxConsecutiveHits)` 提供者读取（生产实现读 `SettingsService`），`minInterval` 与 `resetAfterSuccesses` 仍来自 `GateProperties`。
  - 每次状态变化（进入/退出冷却、STOPPED、恢复、计数变化）写入 `GateStateStore`（`setting` key `gate_state`，JSON：`mode`、`cooldownUntil`、`consecutiveHits`、`consecutiveSuccesses`）；启动时从中恢复。**持久化在闸门锁外通过短事务完成**：闸门在锁内只更新内存并记录"脏"，释放锁后由调用方线程写入；不得在持有闸门锁时等待数据库连接以外的东西。
  - `status()`/`cooldownRemaining()` 改为读取 `@Volatile` 快照，不再等待闸门锁（Plan 1 遗留问题：状态查询会被进行中的请求阻塞）。
  - 新增状态变化监听：`fun onChange(listener: (GateStatus) -> Unit)`，供 SSE 使用。
- README 风控一节改为：冷却与停止状态会保存，重启不会清空；停止后在界面点"恢复"。

- [ ] **Step 1:** 写 `SettingsServiceTest`：无记录时返回默认值；`update` 后 `get` 返回新值；min > max → `BadRequestException`。
- [ ] **Step 2:** 写 `BilibiliGatePersistenceTest`：一次风控后新建闸门实例（同一个 store）仍处于 COOLDOWN 且 `cooldownUntil` 相同；STOPPED 跨实例保留；`resumeManually` 后 store 为 OPEN；把 `cooldownBaseMinutes` 设为 10 后第一次风控冷却 10 分钟；另起线程持有闸门（block 内阻塞）时 `status()` 立即返回。
- [ ] **Step 3:** 写 `GateControllerTest`：`GET /api/gate` 字段；`POST /api/gate:resume` 在 OPEN 时 400、STOPPED 时 200 且变为 OPEN。
- [ ] **Step 4:** 失败 → 实现 → 通过（含既有 `BilibiliGateTest` 全部通过）。
- [ ] **Step 5:** Commit `feat: 设置服务、闸门状态持久化与恢复接口`

### Task 3: 任务引擎（JobRunner）与任务接口

**Files:**
- Create: `service/job/JobHandler.kt`, `service/job/StepOutcome.kt`, `service/job/JobContext.kt`, `service/job/JobRunner.kt`, `service/job/JobService.kt`, `service/job/JobPersister.kt`, `bootstrap/JobRecovery.kt`
- Create: `controller/JobController.kt`, `dto/JobResponse.kt`, `dto/CreateJobRequest.kt`
- Test: `service/job/JobRunnerTest.kt`, `service/job/JobServiceTest.kt`, `controller/JobControllerTest.kt`

**Interfaces:**
- Consumes: `BilibiliGate`（`status()`、`onChange`）、`SettingsService`、`JobRepository`
- Produces:
  ```kotlin
  interface JobHandler {
      val type: JobType
      /** 任务开始前调用一次：校验参数、计算 total、初始 cursor。抛 BadRequestException 表示参数非法。 */
      fun prepare(params: String): Prepared            // data class Prepared(val total: Int?, val cursor: String?)
      /** 执行一步：最多一次 B 站请求 + 一个短事务。 */
      fun step(ctx: JobContext): StepOutcome
  }
  data class JobContext(val jobId: Long, val params: String, val cursor: String?)
  sealed interface StepOutcome {
      data class Progress(val cursor: String?, val doneDelta: Int, val failedDelta: Int = 0, val message: String? = null) : StepOutcome
      data class Finished(val message: String? = null) : StepOutcome
  }
  class JobService {
      fun create(type: JobType, pace: Pace, params: String): JobResponse   // 调 handler.prepare，存 QUEUED
      fun list(): List<JobResponse>                                         // 最近 50 个
      fun pause(id: Long); fun resume(id: Long); fun cancel(id: Long)
      fun activeOrQueued(type: JobType): Job?                               // 防止同类任务重复排队
  }
  data class JobResponse(val id: Long, val type: JobType, val status: JobStatus, val pace: Pace, val total: Int?, val done: Int,
      val failed: Int, val message: String?, val createdAt: Instant, val startedAt: Instant?, val finishedAt: Instant?, val cooldownUntil: Instant?)
  data class CreateJobRequest(val type: JobType, val pace: Pace = Pace.NORMAL, val params: Map<String, Any?> = emptyMap())
  ```
- 端点：`GET /api/jobs`、`POST /api/jobs`（同类型已有 QUEUED/RUNNING/COOLDOWN/PAUSED/STOPPED_RISK 任务 → 400"已有同类任务未完成"）、`POST /api/jobs/{id}:pause`、`:resume`、`:cancel`。
- 状态机（`JobRunner`，单个后台虚拟线程，`@PostConstruct` 启动、`@PreDestroy` 停止）：
  - 空闲时取最早的 `QUEUED` → `RUNNING`（设置 `startedAt`）。
  - 每步调用 `handler.step`，在短事务里写回 `cursor/done/failed/message/updatedAt`；`Finished` → `DONE`（`finishedAt`）。
  - 步与步之间等待 `Pace` 对应区间内的随机秒数（读 `SettingsService`），等待可被暂停/取消/停机立即打断（`ReentrantLock` + `Condition`）。
  - `step` 抛 `RiskControlException` 或 `RiskCooldownException(非 null)` → 任务 `COOLDOWN`（`cursor` 不前进，下一次重试同一步）；runner 等到 `gate.status().mode == OPEN` 后自动转回 `RUNNING` 继续。
  - 抛 `RiskCooldownException(null)`（闸门 STOPPED）→ `STOPPED_RISK`；用户在闸门恢复后对任务点"继续" → `QUEUED`。
  - 抛 `NotLoggedInException` → `FAILED`，`message = "登录已失效，请重新登录"`。
  - 抛 `BilibiliApiException` → 该步计为失败（`failedDelta = 1`）由 handler 自行决定是否跳过当前项；若 handler 不捕获，runner 记录 message 并把任务置为 `FAILED`。
  - 其他异常 → `FAILED`，message 为中文概述（不含堆栈和内部信息），并 error 日志。
  - `pause` → 当前步结束后 `PAUSED`；`resume` → `QUEUED`；`cancel` → 当前步结束后 `CANCELLED`（对 QUEUED/PAUSED/STOPPED_RISK 立即生效）。
  - 同一时间只有一个任务处于 RUNNING/COOLDOWN。
- `JobRecovery`（`ApplicationRunner`，可重复执行）：启动时把 `RUNNING` 置回 `QUEUED`；`COOLDOWN` 保持（闸门状态已持久化）。
- `JobRunner` 通过 `JobEvents`（Task 4 提供；本任务先定义接口 `fun interface JobEventSink { fun jobChanged(job: JobResponse) }`，默认空实现）发出每次状态/进度变化。

- [ ] **Step 1:** 写 `JobRunnerTest`（用一个假 handler、可控时钟/等待、假闸门状态）：
  - `runsQueuedJobToDone()`：3 步后 DONE，done=3，等待被调用 2 次且时长在 NORMAL 区间内。
  - `riskHitMovesToCooldownThenResumesSameStep()`：第 2 步抛 `RiskControlException`，任务 COOLDOWN 且 cursor 未前进；闸门变 OPEN 后重试第 2 步并完成。
  - `gateStoppedMovesToStoppedRisk()`；`resumeAfterStoppedRequeues()`。
  - `pauseTakesEffectAfterCurrentStep()`、`cancelQueuedImmediately()`。
  - `notLoggedInFails()`、`unexpectedExceptionFailsWithoutLeakingDetails()`。
  - `onlyOneActiveJob()`：两个 QUEUED，第二个在第一个 DONE 后才开始。
- [ ] **Step 2:** 写 `JobServiceTest`：重复创建同类型 → 400；`prepare` 抛 BadRequest 时不入库。写 `JobControllerTest`：创建/列表/暂停/继续/取消的状态码与 JSON 字段。写一个 `JobRecovery` 测试：RUNNING → QUEUED，COOLDOWN 保持。
- [ ] **Step 3:** 失败 → 实现 → 通过。
- [ ] **Step 4:** Commit `feat: 后台任务引擎与任务接口`

### Task 4: SSE 事件流与防睡眠

**Files:**
- Create: `component/events/EventHub.kt`（实现 `JobEventSink`，并订阅闸门 `onChange`）, `controller/EventController.kt`
- Create: `component/KeepAwake.kt`
- Test: `component/events/EventHubTest.kt`, `controller/EventControllerTest.kt`, `component/KeepAwakeTest.kt`

**Interfaces:**
- Produces: `GET /api/events` → `text/event-stream`；连接建立时先发送当前闸门状态（`event: gate`）和所有非终态任务（每个一条 `event: job`），之后推送变化；每 25 秒发送注释心跳 `: ping`。`EventHub` 用线程安全集合保存 `SseEmitter`（超时 0 = 不超时），发送失败的 emitter 移除。
- `KeepAwake`：订阅任务变化；当存在 RUNNING/COOLDOWN 任务且 `os.name` 含 "Mac" 时启动 `caffeinate -i -w <ProcessHandle.current().pid()>`（进程启动器可注入），全部结束时 `destroy()`；启动失败只 warn 一次。

- [ ] **Step 1:** 写 `EventHubTest`：注册假 emitter 后 `jobChanged` 被发送为 `job` 事件、JSON 含 `id/status/done`；发送抛 IOException 的 emitter 被移除；闸门变化发送 `gate` 事件。
- [ ] **Step 2:** 写 `EventControllerTest`（full-context MockMvc，带 `X-Bili-Follower` 头）：返回 `text/event-stream` 且首个事件为 `gate`；不带头 → 403。
- [ ] **Step 3:** 写 `KeepAwakeTest`：有活动任务时启动器被调用一次且参数含当前 pid；任务结束后进程被销毁；非 macOS 不启动。
- [ ] **Step 4:** 失败 → 实现 → 通过。Commit `feat: 任务与风控状态的 SSE 推送及防睡眠`

### Task 5: 关注动态视频流（SYNC_FEED）

**Files:**
- Create: `component/bilibili/BilibiliFeedApi.kt`, `component/bilibili/dto/BiliFeedPage.kt`（及所需的小 DTO）
- Create: `service/job/SyncFeedHandler.kt`, `service/VideoPersister.kt`
- Test: `service/job/SyncFeedHandlerTest.kt`, `service/VideoPersisterTest.kt`
- Test fixtures: `src/test/resources/bilibili/feed_page1.json`, `feed_page2.json`, `feed_empty.json`

**Interfaces:**
- Produces:
  ```kotlin
  data class FeedVideo(val mid: Long, val bvid: String, val title: String, val cover: String, val pubAt: Instant, val durationSeconds: Int)
  data class FeedPage(val videos: List<FeedVideo>, val offset: String?, val hasMore: Boolean, val oldestPubAt: Instant?)
  class BilibiliFeedApi { fun page(offset: String?, page: Int): FeedPage }   // 非免检
  class VideoPersister {
      /** 写入视频（按 bvid 去重），每个 mid 只保留最新 5 条；更新 follower.lastUploadAt = max(旧值, 最新视频时间)。只处理本地存在的 mid。 */
      fun saveVideos(videos: List<FeedVideo>, source: VideoSource)
      /** 动态完整回溯到 cutoff 后：未在 seenMids 中出现且仍是关注的人，quietSince = min(旧值, cutoff)（旧值为空则 cutoff）。 */
      fun markQuietSince(cutoff: Instant, seenMids: Set<Long>)
  }
  ```
- 接口：`GET https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/all?type=video&timezone_offset=-480&page={n}&offset={offset}`（首页不带 offset）。响应 `data { has_more, offset, items[] }`；每个 item：`modules.module_author.mid`、`modules.module_author.pub_ts`（秒）、`modules.module_dynamic.major.archive { bvid, title, cover, duration_text }`；`major` 不是 archive 的条目跳过。`duration_text` 形如 `"12:34"` 或 `"1:02:03"`，解析为秒，解析失败记 0。
- 参数：`{ "lookbackDays": Int? }`（缺省取设置值）。cursor JSON：`{ "offset": String?, "page": Int, "cutoff": epochSeconds, "seen": [mid...] }`。
- 步骤：每步取一页 → `saveVideos` → seen 合并 → `Progress(doneDelta = 本页视频数)`；结束条件：`!hasMore`、或本页最旧视频早于 cutoff、或页数达到 200（硬上限）。只有"早于 cutoff"或"!hasMore"这两种自然结束时才调用 `markQuietSince`；触顶 200 页时不标记并在 message 说明。`total` 为 null（未知）。

- [ ] **Step 1:** 写 `VideoPersisterTest`：同一 mid 写入 7 条后只剩最新 5 条；lastUploadAt 取最大值且不会被更旧的覆盖；非关注 mid 被忽略；`markQuietSince` 只影响未出现的人、保留更早的旧值。
- [ ] **Step 2:** 写 `SyncFeedHandlerTest`（MockRestServiceServer + 样例）：两页后因 `has_more=false` 结束并调用 `markQuietSince`；遇到早于 cutoff 的视频结束；非 archive 条目被跳过；`duration_text` 解析（`"1:02:03"` → 3723）；风控码 → `RiskControlException` 透传给 runner；200 页上限不标记。
- [ ] **Step 3:** 失败 → 实现 → 通过（handler 注册为 Spring bean，runner 通过 `List<JobHandler>` 发现）。
- [ ] **Step 4:** Commit `feat: 通过关注动态补全最近视频`

### Task 6: WBI 密钥与投稿补全（FETCH_UPLOADS、按需刷新），活跃度筛选

**Files:**
- Create: `component/bilibili/NavWbiKeyProvider.kt`（替换并删除 `UnavailableWbiKeyProvider`）, `component/bilibili/BilibiliSpaceApi.kt`, `component/bilibili/dto/BiliArcSearch.kt`
- Create: `service/job/FetchUploadsHandler.kt`, `service/UploadsService.kt`
- Modify: `component/bilibili/dto/BiliNav.kt`（加 `wbi_img { img_url, sub_url }`）, `service/FollowerQueryService.kt`, `dto/FollowerCardResponse.kt`（加 `quietSince: Instant?`）, `controller/FollowerController.kt`
- Test: `component/bilibili/NavWbiKeyProviderTest.kt`, `service/UploadsServiceTest.kt`, `service/job/FetchUploadsHandlerTest.kt`, 更新 `FollowerQueryServiceTest.kt`、`FollowerJsonContractTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  class NavWbiKeyProvider : WbiKeyProvider   // 调 nav（免检），img_url/sub_url 取文件名去扩展名 → WbiSigner.mixinKey；按"UTC 日期"缓存，跨天或签名失败后刷新
  class BilibiliSpaceApi { fun recentUploads(mid: Long, count: Int = 5): List<FeedVideo> }   // 非免检，wbi = true
  class UploadsService {
      /** 查询一个人的最近投稿并保存（source = UPLOADS），设置 uploadsCheckedAt；0 个视频时 quietSince = followedAt ?: EPOCH。 */
      fun refresh(mid: Long): FollowerCardResponse
      /** FETCH_UPLOADS 默认目标：lastUploadAt == null && quietSince == null && (uploadsCheckedAt == null || 早于 30 天前)。 */
      fun defaultTargets(): List<Long>
  }
  ```
- 接口：`GET https://api.bilibili.com/x/space/wbi/arc/search` 参数 `mid, ps=5, pn=1, order=pubdate, platform=web, web_location=1550101, dm_img_list=[], dm_img_str=V2ViR0wgMS4wIChPcGVuR0wgRVMgMi4wIENocm9taXVtKQ, dm_cover_img_str=QU5HTEUgKE5WSURJQSwgTlZJRElBIEdlRm9yY2UgUlRYIDMwNjAgKDB4MDAwMDI1MDQpIERpcmVjdDNEMTEgdnNfNV8wIHBzXzVfMCwgRDNEMTEpR29vZ2xlIEluYy4gKE5WSURJQS), dm_img_inter={"ds":[],"wh":[0,0,0],"of":[0,0,0]}`，经 WBI 签名。响应 `data.list.vlist[] { bvid, title, pic, created(秒), length("mm:ss") }`。
- 端点：`POST /api/followers/{mid}/uploads:refresh` → 更新后的卡片（前台请求，走闸门；未知 mid → 400）。
- FETCH_UPLOADS 参数：`{ "mids": [Long]? }`（缺省用 `defaultTargets()`，上限 500 人；超出截断并在 message 说明）。cursor：剩余 mid 列表的下标。每步处理一个人；`BilibiliApiException`（如账号不存在）计 `failedDelta=1` 并跳过；`total = 人数`。
- 活跃度筛选（替换 Plan 1 规则）：`inactiveMonths = n` 时，`threshold = now - n 个月`，匹配 `(lastUploadAt != null && lastUploadAt < threshold) || (lastUploadAt == null && quietSince != null && quietSince <= threshold)`；`LAST_UPLOAD_DESC` 排序把"未知"排最后，"确认安静"按 quietSince 视为最后更新时间参与排序。

- [ ] **Step 1:** 写 `NavWbiKeyProviderTest`：从 nav 样例 `wbi_img` 得到正确 mixinKey（用 Plan 1 的测试向量对应的 img/sub key）；同一天第二次不再请求；跨天重新请求。
- [ ] **Step 2:** 写 `UploadsServiceTest`：3 个视频 → 保存、lastUploadAt、uploadsCheckedAt；0 个视频 → quietSince = followedAt；`defaultTargets` 只含"未知且 30 天内未查过"的人。
- [ ] **Step 3:** 写 `FetchUploadsHandlerTest`：逐人推进、错误人计失败继续、风控透传、请求 URL 含 `w_rid` 和 `wts`。更新 `FollowerQueryServiceTest`：quietSince 早于阈值的人计入不活跃；晚于阈值或为空不计入。`FollowerJsonContractTest` 加 `quietSince`。
- [ ] **Step 4:** 失败 → 实现 → 通过。Commit `feat: 投稿补全与按需刷新，活跃度判断`

### Task 7: 执行取关（UNFOLLOW）

**Files:**
- Modify: `component/bilibili/BilibiliRelationApi.kt`（加 `modify(fid: Long, act: Int)`）
- Create: `service/job/UnfollowHandler.kt`, `service/UnfollowPersister.kt`
- Modify: `controller/PendingUnfollowController.kt`（加 `POST /api/pending-unfollows:execute`）
- Test: `service/job/UnfollowHandlerTest.kt`, `controller/PendingUnfollowExecuteTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  fun BilibiliRelationApi.modify(fid: Long, act: Int)   // POST https://api.bilibili.com/x/relation/modify，form: fid, act, re_src=11；postFormAction
  // 请求体：{ "pace": "NORMAL" | "NIGHT", "mids": [Long]? }   mids 缺省 = 整个待取关清单（按加入时间升序）
  // 响应：JobResponse
  ```
- 规则：参数在 `prepare` 时固定为"待取关清单中、按加入时间升序的前 `relationWriteCap` 人"（或请求指定且仍在清单中的人，同样截断）；清单为空 → 400"待取关清单为空"。每步一人，**执行前再次确认此人仍在待取关清单中，不在则跳过（计入 done，不发请求）**：`act=2`；成功后在短事务里删除该 follower（关系、视频、待取关行随之删除）；B 站返回"未关注"类业务错误（code 22104 等，以文档为准）视为已完成并删除本地记录；其他 `BilibiliApiException` 计失败、保留在清单里、继续下一人。`total = 人数`。
- 被截断时 message：`"本次最多取关 {cap} 人，剩余 {n} 人留在清单中"`。

- [ ] **Step 1:** 写 `UnfollowHandlerTest`：3 人依次取关、本地记录删除；任务开始后被移出清单的人被跳过且未发请求；B 站返回"未关注"错误码的人视为完成并删除本地记录；第 2 人其他业务错误 → failed=1 且仍在清单；风控 → 透传且该人未被删除；cap=2 时只处理 2 人且 message 正确；请求表单含 `act=2`、`csrf`。
- [ ] **Step 2:** 写 `PendingUnfollowExecuteTest`：清单为空 400；正常返回 QUEUED 的 JobResponse，`total` 正确；已有未完成的 UNFOLLOW 任务时 400。
- [ ] **Step 3:** 失败 → 实现 → 通过。Commit `feat: 执行待取关清单`

### Task 8: 导出与导入关注（FOLLOW_IMPORT）

**Files:**
- Create: `service/ExportService.kt`, `service/ImportService.kt`, `service/job/FollowImportHandler.kt`, `controller/ImportExportController.kt`
- Create: `dto/ExportFile.kt`, `dto/ImportPreviewResponse.kt`, `dto/ImportPreviewItem.kt`
- Test: `service/ImportServiceTest.kt`, `service/ExportServiceTest.kt`, `service/job/FollowImportHandlerTest.kt`, `controller/ImportExportControllerTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  data class ExportFile(val format: String = "bili-follower/v1", val exportedAt: Instant, val followings: List<ExportItem>)
  data class ExportItem(val mid: Long, val uname: String, val sign: String, val groups: List<String>, val followedAt: Instant?, val recentTitles: List<String>)
  data class ImportPreviewItem(val mid: Long, val uname: String, val alreadyFollowing: Boolean)
  data class ImportPreviewResponse(val items: List<ImportPreviewItem>, val total: Int, val alreadyFollowing: Int)
  ```
- 端点：`GET /api/export` → `ExportFile` JSON，`Content-Disposition: attachment; filename="bili-follower-yyyyMMdd-HHmm.json"`；`POST /api/import/preview`（multipart 文件字段 `file`，≤ 5 MB）→ 预览，不写入任何数据；FOLLOW_IMPORT 通过 `POST /api/jobs`，参数 `{ "mids": [Long] }`（1–500，去重；已关注的跳过不计入）。
- 导入格式：本项目 `ExportFile`；或旧 Python 工具的数组格式（元素含 `UID`、`用户名`）。其他格式 → 400"无法识别的文件格式"。UID 必须为正整数。
- FOLLOW_IMPORT：每步一人 `modify(fid, act=1)`；受 `relationWriteCap` 截断（同 Task 7 的 message 规则）；成功后不写本地 follower（下次同步会拉到），message 提示"完成后请点同步"。

- [ ] **Step 1:** 写 `ImportServiceTest`：两种格式都能解析；未知格式 400；重复 UID 去重；已关注标记正确。写 `ExportServiceTest`：分组名与最近标题正确。
- [ ] **Step 2:** 写 `FollowImportHandlerTest`：逐人关注表单 `act=1`；已关注的被 prepare 过滤；cap 截断。写 `ImportExportControllerTest`：导出头部；预览上传；超 5 MB 400。
- [ ] **Step 3:** 失败 → 实现 → 通过。Commit `feat: 导出与导入关注`

### Task 9: 前端事件流、任务页、风控恢复

**Files:**
- Create: `frontend/src/lib/events.ts`, `frontend/src/lib/events.test.ts`, `frontend/src/composables/useLiveState.ts`, `frontend/src/pages/TasksPage.vue`, `frontend/src/components/JobCard.vue`
- Modify: `frontend/src/lib/types.ts`, `frontend/src/router.ts`, `frontend/src/layouts/AppLayout.vue`, `frontend/src/components/RiskBanner.vue`

**Interfaces:**
- Produces:
  ```ts
  export function parseSse(chunk: string, carry: string): { events: { event: string; data: string }[]; carry: string }   // 纯函数，可测试
  export function connectEvents(handlers: { job(j: Job): void; gate(g: GateStatus): void; onReconnect(): void }): () => void   // fetch + ReadableStream，带头，断线 3 秒重连，每次连上调用 onReconnect，返回关闭函数
  export function useLiveState(): { jobs: Ref<Map<number, Job>>; gate: Ref<GateStatus | null>; activeJob: ComputedRef<Job | null> }   // 应用级单例，AppLayout 挂载时连接
  ```
- 路由 `/tasks`（左侧导航"任务"，有活动任务时显示小圆点）。任务页：当前任务卡（类型中文名、进度条 done/total 或"已处理 N 项"、节奏、状态中文、冷却倒计时、暂停/继续/取消按钮、取消二次确认）、历史列表（最近 50 个）。
- 状态中文：排队中、运行中、已暂停、风控冷却中、因风控停止、已完成、失败、已取消。类型中文：获取最近视频（动态）、补全投稿、执行取关、导入关注。
- RiskBanner 改为以 `gate` 事件为准显示倒计时；`STOPPED` 时显示"已因风控停止"并提供"恢复"按钮（二次确认说明"建议等待数小时后再恢复"，调用 `POST /api/gate:resume`）。保留对 API 错误的即时提示。
- 修复 Plan 1 遗留：成员操作结果的 toast 不再重复拼接风控文案（直接使用后端中文 message）。

- [ ] **Step 1:** 写 `events.test.ts`：`parseSse` 处理跨块拆分、多事件、注释心跳、`data` 多行；`connectEvents` 在流结束后 3 秒重连，并在每次（重新）连接成功时调用一次 `onReconnect` 回调（`useLiveState` 用它重新拉取 `GET /api/jobs` 与 `GET /api/gate`）。
- [ ] **Step 2:** 失败 → 实现 → 通过；实现页面与组件；`pnpm test`、`pnpm build` 通过。
- [ ] **Step 3:** Commit `feat(frontend): 实时任务状态、任务页与风控恢复`

### Task 10: 前端功能入口（取关执行、视频补全、导入导出、设置）

**Files:**
- Modify: `frontend/src/pages/PendingPage.vue`, `frontend/src/pages/OrganizePage.vue`, `frontend/src/components/FollowerDrawer.vue`, `frontend/src/components/FollowerCard.vue`, `frontend/src/pages/SettingsPage.vue`, `frontend/src/lib/format.ts`, `frontend/src/components/FollowerGrid.vue`
- Create: `frontend/src/components/StartJobDialog.vue`, `frontend/src/components/ImportDialog.vue`
- Test: `frontend/src/lib/format.test.ts`（扩充）

**Interfaces:**
- `StartJobDialog`：通用确认框，显示任务说明、影响人数、节奏选择（普通 / 夜间慢速，附"夜间约 N 小时"估算 = 人数 × 平均间隔）、"开始"。
- 待取关页："执行取关"启用：打开 `StartJobDialog`（文案："将取关 N 人（本次上限 cap 人），此操作会立即修改你的 B 站账号，且无法撤销"），确认后 `POST /api/pending-unfollows:execute`；有未完成的取关任务时按钮显示"取关进行中…"并链接任务页。
- 整理页头部"获取视频"下拉：①"从关注动态获取"（SYNC_FEED）②"补全活跃度未知的人"（FETCH_UPLOADS，显示人数）；已有同类任务时禁用并提示。动态任务完成后自动刷新列表（监听 `job` 事件 DONE → invalidate followers/groups）。
- 抽屉"刷新投稿"按钮 → `POST /api/followers/{mid}/uploads:refresh`。
- 卡片"最后更新"：有 lastUploadAt → "x 天前"；否则有 quietSince → "超过 N 天未更新"（N = 现在与 quietSince 的天数）；否则"未知"。
- 设置页新增"请求节奏"、"动态回溯天数"、"单次取关/关注上限"、"风控冷却"表单（`GET/PUT /api/settings`，保存成功 toast，校验错误显示后端消息）；"数据"区：导出按钮（下载文件）、导入按钮（`ImportDialog`：上传 → 预览列表，可勾选未关注的人 → `StartJobDialog` → 创建 FOLLOW_IMPORT 任务）。
- 首次登录同步完成后（本地还没有任何视频），在整理页顶部显示一次提示条："要从关注动态获取最近视频吗？" → 点击即打开 `StartJobDialog` 创建 SYNC_FEED；关闭后不再出现（localStorage 记住）。（设计文档 5.8）
- 修复 Plan 1 遗留：网格后续页加载失败时在底部显示"加载失败，重试"行，而不是一直显示骨架。

- [ ] **Step 1:** 扩充 `format.test.ts`：活跃度文案三种情况；夜间时长估算。
- [ ] **Step 2:** 失败 → 实现 → 通过；`pnpm test`、`pnpm build`、`./gradlew bootJar` 通过。
- [ ] **Step 3:** Commit `feat(frontend): 取关执行、视频补全、导入导出与设置`

### Task 11: 文档与整体验证

**Files:**
- Modify: `README.md`, `AGENTS.md`（如有新命令）, `docs/superpowers/specs/2026-11-30-bili-follower-design.md`（在"已确定的设计"中注明 Ruling P2-1、P2-3）

- [ ] **Step 1:** README 增加：任务与节奏说明、夜间任务需保持 Mac 开机（程序会自动阻止睡眠，合盖仍会睡眠）、风控状态持久化与"恢复"按钮、导入导出格式。
- [ ] **Step 2:** `./gradlew test -PskipFrontend`、`cd frontend && pnpm test && pnpm build`、`./gradlew bootJar` 全部通过；以临时数据目录启动 jar，`curl -H 'X-Bili-Follower: 1' http://127.0.0.1:8080/api/events` 能收到首个 `gate` 事件。
- [ ] **Step 3:** Commit `docs: Plan 2 使用说明`

### Task 12: 真实账号验证（需用户在场，逐项征得同意）

- [ ] **Step 1（只读）：** 用户已登录的情况下，创建 `SYNC_FEED` 任务，`lookbackDays = 7`、普通节奏；观察任务完成、卡片出现封面、日志无风控。记录动态流实际字段与分页行为到设计文档第 7 节第 2 项，必要时修正解析。
- [ ] **Step 2（只读）：** 对 3 个"活跃度未知"的人执行 `FETCH_UPLOADS`；确认未出现 -352；记录到设计文档第 7 节第 3 项，必要时修正参数。
- [ ] **Step 3（写操作，必须先征得用户同意并由用户指定人选）：** 把用户指定的 1 人加入待取关并执行取关；确认 B 站已取关后，用导入功能（或 `FOLLOW_IMPORT` 任务）重新关注此人，再同步确认恢复。
- [ ] **Step 4:** Commit `docs: 记录动态流、投稿接口与取关的真实账号验证结果`
