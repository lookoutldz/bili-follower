# bili-follower

本地运行的 B 站关注整理工具：同步你的关注列表，按分组整理、批量移动、标记待取关。Kotlin + Spring Boot 后端，Vue 3 前端，打包为单个 jar。

设计文档：`docs/superpowers/specs/2026-11-30-bili-follower-design.md`

## 前置条件

- JDK 25
- pnpm（仅构建时需要，用于打包前端）

## 构建与运行

```bash
./gradlew bootJar
java -jar build/libs/bili-follower.jar
```

启动后会自动用默认浏览器打开 `http://localhost:8080/`，扫码登录即可。

- 不自动打开浏览器：`--bili-follower.open-browser=false`
- 修改端口：`--server.port=8081`
- 修改数据目录：`--bili-follower.data-dir=/path/to/dir`

## 开发模式

两个终端分别运行：

```bash
./gradlew bootRun --args='--spring.profiles.active=dev'
cd frontend && pnpm dev
```

前端开发服务器（`http://localhost:5173`）会把 `/api` 代理到后端。

## 同步

登录后会自动同步一次关注列表和分组。之后如果在 B 站网页或手机上改过分组、关注或取关了别人，请先点整理页右上角的「同步」再整理：移动、移出分组时会根据本地记录计算每个人的新分组，本地数据过期可能会覆盖你在 B 站上的改动。按钮旁会显示上次同步的时间。

## 数据目录

数据保存在 `~/.bili-follower`（目录权限 700，文件权限 600），包含 SQLite 数据库和**登录 Cookie**。请勿分享或上传该目录。需要重置时直接删除整个目录即可（会同时退出登录）。

## 安全说明

- 服务只绑定 `127.0.0.1`，不对局域网开放。
- 本地访问过滤器会拒绝 Host 不是 localhost/127.0.0.1 的请求、缺少 `X-Bili-Follower: 1` 头的非 GET 请求、来自其他站点的 Origin，以及浏览器标记为跨站（`Sec-Fetch-Site` 不是 `same-origin`/`none`）的请求。
- 所有接口（包括 GET）都要求 `X-Bili-Follower: 1` 头，前端每个请求都会带上；其他网站无法通过 `<img>`、链接等方式调用接口（例如轮询扫码状态、换绑账号）。静态页面不受此限制。
- 登录 Cookie 只保存在后端，不会发送给前端。

## 风控处理

- 对 B 站的请求串行发送，最小间隔 1 秒。
- 触发风控后进入冷却：冷却期间不会再请求 B 站。冷却时间初始 1 小时，每次连续触发翻倍（1、2、4、8 小时），最长 8 小时；连续成功 50 次后重新从 1 小时算起。初始冷却时长、最长冷却时长和停止前允许的连续触发次数可以在设置中修改。页面顶部会显示剩余时间。
- 连续触发 5 次后进入「已停止」状态，不再请求 B 站，直到在界面上点「恢复」。建议至少等待数小时再恢复。
- 冷却与停止状态会保存，重启应用不会清空。冷却期间继续请求很可能让 B 站加重风控。
