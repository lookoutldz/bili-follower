# bili-follower 设计文档

日期：2026-11-30
状态：草案，待确认

## 1. 背景与目的

用户在 B 站关注了 500 多个 UP 主（当前 561 个），想要**整理关注**：分组和清理。现有的 Python + tkinter 工具（`~/Workspace/forks/bilibili-follow-manager`）能拉列表、批量取关、导入导出，但存在这些问题：

- 界面简陋，只是一张纯文本表格，没有头像；
- 不支持分组；
- 看不到 UP 主最近发了什么，难以判断"这是谁、还感不感兴趣"。

bili-follower 是一个全新项目，目标是做成**好看、顺手的本地整理工具**：

- 卡片上的信息要足够完整（头像、签名、互关 / 认证、最近视频的封面和标题），让用户**一眼就能决定**某人该放哪个分组、要不要取关，判断的心智负担要低；
- 手动整理是主路径；AI 辅助分组是可选的高级功能，填了 API Key 才启用。

使用者：目前只有用户本人，在自己的 Mac 上使用；以后可能分享给朋友。

## 2. 目标、非目标、反目标

**目标**
- 扫码登录 B 站，登录状态在本地持久保存。
- 卡片网格浏览全部关注，支持按分组、互关、认证、活跃度、关注时间等条件筛选、排序和搜索。
- 手动分组：多选后"移到分组"或"加入分组"，也可以拖到左栏的分组上；支持新建、重命名、删除分组。所有分组改动同步到 B 站。
- 清理：自动识别已注销账号；"待取关"作为暂存清单，确认后才执行，可以立即执行，也可以排进夜间慢速任务。
- 最近视频：通过关注动态视频流批量获取；对单个 UP 主按需获取；可选夜间慢速补全。
- 可选的 AI 分组建议：支持 Anthropic 和 OpenAI 兼容接口，只给出建议，由用户审阅后才写入 B 站。
- 导出 / 导入关注列表，导入时兼容旧 Python 工具导出的格式。

**非目标（v1 不做）**
- 看视频、刷动态，即不做内容阅读器；
- 多账号；
- 评论、私信、动态管理；
- 部署到服务器、云端运行、手机端；
- Cookie 自动续期：过期了就重新扫码；
- 自带 Java 运行环境的安装包（`jpackage`）：以后分享给朋友时再做，但现在的设计不能阻碍它。

**反目标（即使功能都能用，只要出现以下情况就算失败）**
- 因为工具发出的请求导致账号被风控，或者更严重的后果；
- 未经用户明确确认，就执行了取关或分组写入；
- Cookie 或 API Key 泄露：被写进日志、返回给前端、提交进 git，或者被其他网页通过 localhost 调用利用；
- 界面依然简陋、丑。

## 3. 约束

- **B 站接口都是非公开的网页内部接口**（参考社区整理的 bilibili-API-collect），随时可能变化。写操作需要带 `csrf`（取值为 Cookie 中的 `bili_jct`）。
- **风控**：按请求频率和请求"像不像浏览器"来判断，触发后返回 `code=-352`、`-412` 或 HTTP 412。具体阈值 B 站没有公开。所有对 B 站的请求都必须经过统一的限速器。
- 应用只在本机运行，为单个用户服务。
- 运行环境：macOS，已有 JDK 25 和 21（Temurin）、Node 24、pnpm 12。
- 用户的开发规范：Kotlin 规范，Spring Boot 分层结构（Controller-Service-Repository、构造器注入、`@ConfigurationProperties`），Vue 3 Composition API 加 `<script setup>`，Gradle Wrapper，新的 Node 项目用 pnpm。

## 4. 方案比较（已选定方案 1）

| 方案 | 内容 | 取舍 |
|---|---|---|
| **1. Spring MVC + SQLite + shadcn-vue（已选）** | Spring Boot（Kotlin，同步写法加虚拟线程）、`RestClient`、JPA + SQLite + Flyway；Vue 3 + Vite + Tailwind + shadcn-vue | 样式最自由，最容易做出 B 站粉色调；前端要自己拼的界面多一些 |
| 2. 同上，但前端用 Naive UI | 现成的完整组件库 | 开发快，但组件库味道重，深度定制要跟它的主题系统较劲 |
| 3. Ktor 代替 Spring | 更轻 | 偏离用户熟悉的 Spring 体系，配置、异常处理、数据库都要自己搭 |

放弃的方案：WebFlux 加协程（对单用户本地工具没有好处）；JSON 文件代替数据库（做断点续跑和筛选查询会很别扭）。

用户自己的 Looko 库（`looko-web-mvc` 等）：**v1 不引入**。响应直接返回业务 DTO，错误由全局异常处理统一转换。（这是我的决定，用户可以否决。）

## 5. 已确定的设计

### 5.1 形态与打包

- 单个 Gradle 项目（Kotlin DSL）：Spring Boot 代码放在仓库根目录的 `src/`，前端放在 `frontend/`（Vite 项目，用 pnpm 管理）。
- 用 `com.github.node-gradle.node` 插件在 `processResources` 之前执行 `pnpm install` 和 `pnpm build`，把 `frontend/dist` 复制进 jar 的 `static/` 目录。`./gradlew bootJar` 一条命令产出 `build/libs/bili-follower.jar`。
- 运行方式：`java -jar bili-follower.jar`，启动后自动用系统默认浏览器打开首页。可以关闭这个行为。
- 开发时：后端用 `./gradlew bootRun`（端口 8080），前端用 `pnpm dev`（Vite 开发服务器，把 `/api` 代理到 8080）。
- 前端使用 **hash 路由**（`/#/settings`），这样就不需要后端为前端路由做兜底转发。

### 5.2 本地数据与安全

- 数据目录：`~/.bili-follower/`，可以通过配置项覆盖。里面放 SQLite 数据库 `bili-follower.db`，程序首次创建时把目录权限设为 `700`、数据库文件设为 `600`。
- **服务只监听 `127.0.0.1`**，不监听 `0.0.0.0`。端口默认 8080，可以配置。
- **防止其他网页调用本地接口**：任何网页都可以向 `localhost:8080` 发请求，可能被利用来批量取关。因此：
  - 所有 `/api/**` 请求都校验 `Host` 头必须是 `localhost:<port>` 或 `127.0.0.1:<port>`，防 DNS 重绑定攻击；
  - 所有修改数据的请求（POST、PUT、PATCH、DELETE）都要求带自定义请求头 `X-Bili-Follower: 1`，并且 `Origin` 头（如果有）必须与本服务同源。带自定义请求头的跨源请求会先触发 CORS 预检，而服务端不开放 CORS，所以浏览器会直接拦下；
  - 不开放任何 CORS。
- Cookie（`SESSDATA`、`bili_jct`、`DedeUserID`、`buvid3` 等）和 AI API Key 都存在数据库里。**接口永远不把它们返回给前端**：API Key 只返回"已设置"和末 4 位。日志也不打印这些值。
- 项目 `.gitignore` 要排除构建产物、`node_modules`、`.superpowers/`、本地数据。

### 5.3 B 站接口客户端

统一封装在 `component/bilibili/` 下，所有请求都经过**限速器**（见 5.4）。请求头模拟浏览器：固定一个 UA，`Referer: https://www.bilibili.com/`，`Origin` 视接口需要设置。

| 用途 | 接口 | 说明 |
|---|---|---|
| 扫码登录 | `GET passport.bilibili.com/x/passport-login/web/qrcode/generate`、`.../qrcode/poll` | 登录成功时从响应的 Set-Cookie 中取出 Cookie。二维码由前端根据返回的 URL 生成并显示 |
| 设备标识 | `GET /x/frontend/finger/spi` | 获取 `buvid3`、`buvid4`，减少被风控的可能 |
| 当前用户与 WBI 密钥 | `GET /x/web-interface/nav` | 返回 `-101` 表示未登录或已过期，前端引导重新扫码；`wbi_img` 中包含 WBI 签名用的 img_key 和 sub_key（每天刷新一次） |
| 关注列表 | `GET /x/relation/followings?vmid=&pn=&ps=50` | 每条记录包含 `mid`、`uname`、`face`、`sign`、`mtime`（关注时间）、`attribute`（2 = 单向关注，6 = 互关）、`official_verify`、`vip`、`tag`（所在分组 ID 列表） |
| 关注 / 取关 | `POST /x/relation/modify`（`act=1` 关注，`act=2` 取关） | 写操作 |
| 分组列表 | `GET /x/relation/tags` | 包含特殊分组：`0` 默认分组，`-10` 特别关注 |
| 分组管理 | `POST /x/relation/tag/create`、`tag/update`、`tag/del` | 写操作 |
| 分组成员 | `POST /x/relation/tags/addUsers`（整体设置为指定分组）、`copyUsers`（追加分组）、`moveUsers`（从某组移到某组） | `fids`、`tagids` 均为逗号分隔，可以批量 |
| 关注动态视频流 | `GET /x/polymer/web-dynamic/v1/feed/all?type=video&offset=` | 按时间倒序，带分页游标 |
| 某个 UP 主的投稿 | `GET /x/space/wbi/arc/search?mid=&ps=&pn=` | 需要 WBI 签名，并补齐网页端会带的浏览器环境参数（如 `dm_img_list` 等）；风控最严，只用于按需查询和夜间任务 |

返回值的处理：`code=0` 表示成功；`-101` 表示需要重新登录；`-352`、`-412` 或 HTTP 412 表示**被风控**，抛出专门的异常；其他非 0 的 code 视为业务失败，带上 `message`。

### 5.4 限速与后台任务

- **全局只有一个 B 站请求通道**：所有对 B 站的请求串行执行，相邻两次请求之间至少间隔一个最小时间。
  - 前台操作（用户点按钮、打开页面触发的请求）：最小间隔约 1 秒；
  - 后台任务：默认"普通"节奏，随机间隔 3～8 秒；可以切换为"夜间"节奏，随机间隔 30～90 秒。具体数值放进设置项。
  - **"排进夜间任务"**（用户已确认）的意思是：**马上开始**，以夜间节奏运行。v1 不做定时执行。界面上用户每次发起任务时选择节奏，默认"普通"。
  - 一旦遇到风控：当前任务进入"风控冷却中"状态，冷却期间**拦截所有对 B 站的请求**（只放行登录状态检查 `nav` 和扫码登录）；界面照常显示本地缓存，按钮旁边显示冷却倒计时。
  - **冷却结束后自动继续**（用户已确认）。如果再次被风控，**冷却时间按指数退避**（用户已确认）：基础 1 小时，连续第 n 次风控冷却 `1h × 2^(n-1)`，即 1h → 2h → 4h → 8h。
  - 以下几项是实现者的决定：冷却时间封顶 8 小时；**连续第 5 次风控后停止自动续跑**，任务改为"因风控停止"，等用户手动处理；连续成功完成 50 次请求，或者整个任务完成后，连续风控计数清零。基础时长、封顶时长和最大次数都可以在设置中修改。用户在冷却期间也可以手动暂停或取消任务。
  - 冷却等待期间任务仍然算"运行中"，所以 `caffeinate` 保持开启，避免 Mac 睡眠导致无法自动续跑。
- **任务类型**：
  - `SYNC_FOLLOWINGS`：全量同步关注列表和分组（约 12 页，每页 50 人）；
  - `SYNC_FEED`：翻关注动态视频流，往回翻到 N 天前（默认 180 天）或者翻到底为止，写入视频表，并更新每个 UP 主的"最后发视频时间"；
  - `FETCH_UPLOADS`：对指定的一批人逐个查投稿。默认对象是"活跃度未知"的人，即最近一次 `SYNC_FEED` 覆盖的时间窗口内没出现过、并且 `uploads_checked_at` 为空或早于 30 天前的人；也可以指定选中的人；
  - `UNFOLLOW`：执行待取关清单；
  - 取关和关注这类关系写入任务有**单次上限**，默认每次最多 100 人，可以在设置中修改，超出部分留在清单里下次再执行。B 站自己的每日上限不清楚，遇到相应的错误码时按风控处理。（实现者的决定。）
  - `APPLY_GROUPS`：把一份分组方案写入 B 站（创建分组、批量加入分组）。
- 任务状态存进数据库：排队中、运行中、已暂停、因风控停止、已完成、失败；同时记录进度和游标，**程序重启后可以续跑**。同一时间只运行一个任务。
- 进度通过 SSE（`GET /api/events`，前端用 fetch 流式读取以便带自定义请求头）实时推送给前端。
- macOS 防睡眠：任务运行期间启动 `caffeinate -i -w <本进程 pid>`，任务结束后关闭；在非 macOS 系统上跳过这一步。
- **Plan 2 裁定**：
  - P2-1：`POST /api/sync/followings` 保持同步执行，不做成任务（只有十几个请求；代价是同步时页面要等，关注数很大时再改）。
  - P2-3：「最后更新」的确认信息存成 `follower.quiet_since`（可空时间戳），含义是"确认从该时间点到检查时刻没有投稿"。动态流完整回溯到截止时间后，未出现的人 `quiet_since = 截止时间`（已有更早的值则保留）；投稿接口查到 0 个视频时 `quiet_since = followed_at`（为空则用 Unix 纪元）。

### 5.5 数据模型（SQLite，用 Flyway 管理表结构）

- `account`：当前登录账号（mid、昵称、头像）以及 Cookie。只有一行。
- `follower`：mid（主键）、uname、face、sign、official_desc、official_type、vip_status、is_mutual、followed_at（来自 `mtime`）、is_deactivated、last_upload_at（可为空）、uploads_checked_at（可为空）、synced_at。
- `follow_group`：tag_id（主键）、name、count、is_special（是否为 0 或 -10 这类特殊分组）。
- `follower_group`：(mid, tag_id) 关系表。
- `video`：bvid（主键）、mid、title、cover、pub_at、duration、来源（动态流 / 投稿接口）。每个 UP 主只保留最近的若干条（比如 5 条）。
- `pending_unfollow`：mid、加入时间、备注。
- `job`：id、类型、状态、参数（JSON）、进度、游标、错误信息、创建 / 开始 / 结束时间。
- `ai_run` 和 `ai_suggestion`：一次 AI 分组请求，以及每个人的建议（mid、建议分组名、理由、采纳状态）。
- `setting`：key/value，用来存限速节奏、动态回溯天数、AI 配置等。

**B 站是分组的权威来源**，本地只是镜像。分组写操作成功后才更新本地数据；任何一次同步都会用 B 站的数据覆盖本地分组。

已注销识别：`uname == "账号已注销"`，以 B 站实际返回的为准，并结合默认头像判断。

活跃度：`last_upload_at` 为空时，界面显示"未知"，而**不是**"不活跃"。只有在动态流的时间窗口里确认没出现、或者查过投稿确认最近没更新时，才计入"N 个月没更新"筛选。排序时"未知"排在最后。（实现者的决定。）

### 5.6 分组操作的语义

- **移到分组**（用户已确认）：执行后，选中的人**只属于目标分组**；原来所在的其他自定义分组全部移除，**"特别关注"（-10）保持不变**。不管当前在看哪个分组或用了什么筛选，结果都一样。`:move` 只需要目标 tagId 和 mid 列表，不需要源分组。具体用 `addUsers` 还是其他接口，按第 7 节的验证结果决定。
- **加入分组**：保留原有分组，再追加目标分组（`copyUsers`）。
- **移出分组**：从当前查看的分组中移除。
- 删除分组：B 站会把组内的人移回默认分组，但不会取关。删除前要弹窗确认。
- 这些都是少量写请求，**立即执行**（走前台限速），并显示每一项的结果；只有 AI 分组方案的批量写入才走 `APPLY_GROUPS` 后台任务。

### 5.7 HTTP API（后端提供给前端）

全部挂在 `/api` 下，前端用 DTO 交互，并按 5.2 做请求校验。

- 认证：`POST /api/auth/qrcode`（生成二维码），`GET /api/auth/qrcode/{key}`（轮询扫码状态），`GET /api/auth/me`，`POST /api/auth/logout`（清空本地 Cookie）
- 关注：`GET /api/followers`（筛选、排序、分页参数；返回卡片所需的数据，含最近 3 个视频），`GET /api/followers/{mid}`（详情，含最近视频），`POST /api/followers/{mid}/uploads/refresh`（按需拉取投稿）
- 分组：`GET /api/groups`，`POST /api/groups`，`PATCH /api/groups/{tagId}`，`DELETE /api/groups/{tagId}`，`POST /api/groups/{tagId}/members:move`、`:add`、`:remove`（请求体为 mid 列表）
- 待取关：`GET /api/pending-unfollows`，`POST /api/pending-unfollows`，`DELETE /api/pending-unfollows`（请求体为 mid 列表）
- 任务：`GET /api/jobs`，`POST /api/jobs`（指定类型和参数），`POST /api/jobs/{id}:pause`、`:resume`、`:cancel`，`GET /api/jobs/events`（SSE）
- AI：`GET /api/ai/settings`（Key 打码返回），`PUT /api/ai/settings`，`POST /api/ai/settings:test`，`POST /api/ai/runs`（发起一次建议），`GET /api/ai/runs/{id}`，`POST /api/ai/runs/{id}:apply`（应用被采纳的建议，生成 `APPLY_GROUPS` 任务）
- 其他设置：`GET /api/settings`，`PUT /api/settings`
- 导入导出：`GET /api/export`（下载 JSON），`POST /api/import`（上传 JSON，只解析并返回预览；实际批量关注要用户确认后作为任务执行）

列表接口需要分页：关注人数可以超过几千，单页最多 200 条，前端用虚拟滚动加分页加载。

### 5.8 前端

- 技术栈：Vue 3（`<script setup>`）、Vite、TypeScript、Tailwind CSS、shadcn-vue、Vue Router（hash 模式）、TanStack Query for Vue（负责请求缓存，以及加载中、空数据、出错这几种状态），列表用虚拟滚动。
- 视觉：**B 站粉调**。浅色主题是近白背景加 `#FB7299` 作强调色，深色主题用对应的深色背景。默认跟随系统，也可以手动切换。头像用 `<img referrerpolicy="no-referrer" loading="lazy">`，否则会被 B 站图片防盗链拦截。
- 页面：
  1. **整理页（首页）**：左栏是分组列表（全部、未分组、各个分组、特别关注、已注销、待取关，最后是"＋ 新建分组"，每项带人数）。中间是卡片网格，卡片上有头像、昵称、标记（互关、认证、已注销、特别关注）、签名、最近 3 个视频的封面和标题、关注时间、最后更新时间。顶部有搜索、筛选（互关、认证、多少个月没更新、关注时间范围）和排序。勾选卡片后底部出现操作栏：移到分组、加入分组、移出分组、加入待取关；卡片也可以拖到左栏的分组上。点卡片打开右侧抽屉，显示详情和更多视频，抽屉里有"刷新投稿"按钮。
  2. **待取关**：清单、批量移出、"立即执行"或"排进夜间任务"。执行前需要二次确认，并显示人数。
  3. **任务**：当前任务的进度条、历史记录，暂停 / 继续 / 取消，风控提示和冷却倒计时。
  4. **AI 分组**（只在配置了 Key 时显示）：选择范围（未分组 / 选中的人 / 全部）和模式（只用已有分组 / 允许新建分组）→ 发起 → 按分组展示建议，可以逐条或整组采纳、驳回，也可以改成别的分组 → 应用。
  5. **设置**：账号（登录状态、重新登录、退出）、AI（类型、地址、Key、模型、测试连接）、请求节奏、动态回溯天数、主题。
  6. **登录页**：未登录时显示二维码，提示已扫描、已过期，并支持刷新二维码。
- 首次启动且没有缓存时：登录成功后自动执行一次 `SYNC_FOLLOWINGS`，然后提示用户是否执行 `SYNC_FEED`。

### 5.9 AI 分组建议

- 用 Spring AI 的 `ChatClient`，按设置里的类型选择 Anthropic 或 OpenAI 兼容的模型实现，并且**在运行时**根据设置构建客户端：用户在设置页修改后立即生效，不需要重启。
- 发给 AI 的只有**公开信息**：昵称、签名、认证说明、最近几个视频的标题；如果有已有分组，也一并带上。**绝不发送 Cookie 或 UID 以外的账号数据**。
- 每批大约 80～100 人，要求 AI 按结构化 JSON 输出（`mid`、建议分组、简短理由、`confidence`）。低置信度的单独列为"AI 不确定"。
- 结果只是建议，**写入 B 站必须由用户在审阅界面点击"应用"**。
- 失败处理：Key 无效、余额不足、超时、返回格式不对时，都给出清楚的错误提示；批次之间互不影响，失败的批次可以重试。

### 5.10 导入导出

- 导出：当前关注，包含所在分组和最近视频标题，格式为 JSON。
- 导入：支持本项目的导出格式，以及旧 Python 工具的格式（包含 `UID`、`用户名` 字段的数组）。导入后显示预览，并标出"已关注"、"未关注"；用户勾选后，作为任务按后台节奏逐个关注。v1 **只恢复关注，不恢复分组**。（实现者的决定。）

### 5.11 测试

- B 站客户端：用 `MockRestServiceServer` 加录制好的 JSON 样例，测试解析逻辑、错误码映射（包括 -101 和 -352）、WBI 签名（用已知的测试数据验证）。
- 限速器和任务：用可控的时钟测试最小间隔、遇到风控时的暂停与冷却、断点续跑。
- Service 层：在临时 SQLite 文件上跑集成测试，覆盖分组移动语义（保留特别关注）、同步时的覆盖逻辑、已注销识别。
- 安全：测试 Host 校验、自定义请求头校验、`Origin` 不同源时会被拒绝、Key 和 Cookie 不会出现在接口响应里。
- 前端：用 Vitest 测试关键的数据组合逻辑（筛选和多选状态），界面靠手动验证。
- **测试绝不访问真实的 B 站接口。** 真实接口验证由人工进行，见 7。

## 6. 留给实现者决定

- 各依赖的具体版本：Spring Boot、Kotlin、Spring AI、shadcn-vue 等，选当前最新的稳定版本，并且要相互兼容。JVM 工具链用 25。
- 包名（建议 `io.github.lookoutldz.bilifollower` 或类似）、类名、Flyway 脚本命名。
- SQLite 的 Hibernate 方言（`hibernate-community-dialects`）和连接池配置（单连接或 WAL 模式）。
- 虚拟滚动、拖拽、图标库的具体选型。
- 每批发给 AI 的人数、提示词的写法。
- 视频表每个 UP 主保留几条。
- 启动时是否自动打开浏览器的实现方式。

## 7. 实现时必须先验证的事项

以下行为文档无法事先确定，**实现批量功能前必须先用真实账号做小规模验证**（每项只操作 1～2 个人，并告知用户）：

1. `addUsers`、`moveUsers`、`copyUsers` 对"特别关注"（-10）的实际影响，据此确定 5.6 的具体调用方式；
   **已验证（2026-11-30，真实账号，1 人）：** 对只在特别关注里的用户执行"移到分组"（`addUsers`，`tagids` 显式带上 `-10`）后，B 站返回的分组为 `{目标组, -10}`，特别关注保留；随后"移出分组"（`addUsers` 只传 `-10`）恢复为 `{-10}`；删除分组正常。结论：保持当前实现——显式附带 `-10`。不带 `-10` 时 `addUsers` 是否会移除特别关注未测试（有风险，不需要）。另发现：B 站分组名不允许包含 `-` 等特殊字符，会返回错误"分组名称命名不允许包含特殊字符"（应用已原样提示）。
2. 关注动态视频流 `feed/all?type=video` 的分页能往回翻多远，以及返回字段里 UP 主 mid 和视频信息的位置；
3. 投稿接口 `/x/space/wbi/arc/search` 当前需要哪些参数才不会返回 -352。

## 8. 建议写入项目 AGENTS.md 的项目声明

```md
## Project Declarations

### Breaking changes

- Frontend: allowed
- Backend: allowed
- Database schema: allowed
- Existing data: disposable
```

理由：这是单人使用的本地工具，还没有发布，没有外部调用方；本地数据库里的缓存都可以从 B 站重新拉取。等分享给朋友之后，再把 `Database schema` 和 `Existing data` 改成 `compatible` 和 `preserve`。（不涉及服务器部署，所以不需要 `Deployment exposure`。）
