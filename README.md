# bili-follower

本地运行的 B 站关注整理工具：同步你的关注列表，按分组整理、批量移动、标记待取关。Kotlin + Spring Boot 后端，Vue 3 前端，打包为单个 jar。

设计文档：`docs/superpowers/specs/2026-11-30-bili-follower-design.md`

## 下载安装

不想自己构建的话，到 GitHub 的 [Releases](https://github.com/lookoutldz/bili-follower/releases) 页面下载对应系统的安装包。安装包自带 Java 运行环境，不需要另外安装 JDK。

| 系统 | 文件 | 说明 |
|---|---|---|
| macOS（Apple 芯片） | `BiliFollower-<版本>-macos-arm64.dmg` | 打开后把 BiliFollower 拖进「应用程序」 |
| Windows（x64） | `BiliFollower-<版本>-windows-x64.msi` | 安装到当前用户，不需要管理员权限；会创建开始菜单和桌面快捷方式 |
| Windows（x64，免安装） | `BiliFollower-<版本>-windows-x64.zip` | 解压后运行 `BiliFollower\BiliFollower.exe` |
| Linux（x64，Debian / Ubuntu） | `BiliFollower-<版本>-linux-x64.deb` | `sudo apt install ./BiliFollower-<版本>-linux-x64.deb` |
| Linux（x64，免安装） | `BiliFollower-<版本>-linux-x64.tar.gz` | 解压后运行 `BiliFollower/bin/BiliFollower` |

安装包没有经过苹果公证和 Windows 代码签名，第一次打开时系统会拦一下：

- **macOS**：提示「无法验证 BiliFollower 是否包含恶意软件」时点「完成」，然后到「系统设置 → 隐私与安全性」，在下方点「仍要打开」。只需要一次。也可以在终端执行 `sudo xattr -dr com.apple.quarantine /Applications/BiliFollower.app` 后再打开（包里有只读文件，不加 `sudo` 会报权限错误）。
- **Windows**：出现「Windows 已保护你的电脑」时点「更多信息」，再点「仍要运行」。

打开后显示应用窗口；关闭窗口即退出程序，有任务在运行时会先确认。应用已经在运行时再次打开它，会切回已有窗口。安装包内含 Chromium 内核（JCEF），页面缓存放在数据目录的 `jcef/` 下。数据目录与下面自己构建时相同（`~/.bili-follower`），两种方式可以互相切换。

## 自己构建

前置条件：

- JDK 25
- pnpm（仅构建时需要，用于打包前端）

## 构建与运行

在项目根目录一键构建并启动（会先打包最新代码，再运行项目内的 jar）：

```bash
./gradlew bootJar && java -jar build/libs/bili-follower.jar
```

代码没有改动、已经构建过时，可以跳过构建直接启动：

```bash
java -jar build/libs/bili-follower.jar
```

`build/libs/bili-follower.jar` 是构建产物，重新构建或 `./gradlew clean` 会覆盖或删除它；想长期保留某个版本，请把它复制到别处再运行。数据不在这里：以上命令都没有指定数据目录，会直接复用 `~/.bili-follower` 里已有的数据库和登录状态，重新构建或换一个 jar 都不会影响它（见下方「数据目录」）。

启动后会自动用默认浏览器打开 `http://localhost:8080/`（8080 被其他程序占用时改用 8081–8099 中第一个空闲端口，日志里会写明），扫码登录即可。按 `Ctrl+C` 或在「设置 → 程序」里点「退出程序」停止。同一个数据目录同时只能运行一个实例：再启动一次只会打开已在运行的页面，然后退出。

- 界面方式：`--bili-follower.ui=auto|window|browser|none`。`auto`（默认）在安装包自带窗口组件时显示应用窗口，否则用默认浏览器打开；`window` 强制用窗口；`browser` 强制用浏览器；`none` 什么都不打开。`java -jar` 和开发模式没有窗口组件，所以 `auto` 会用浏览器
- 修改端口：`--server.port=8081`。指定的端口被占用时不会换端口，而是报错退出（安装包会弹窗说明）
- 修改数据目录：`--bili-follower.data-dir=/path/to/dir`

### 打安装包

安装包用 `jlink` 裁剪出运行时，再用 `jpackage` 打包，只能打当前系统的包。打包用的 JDK 必须正好是 `gradle.properties` 里 `packagingJdkVersion` 指定的版本，否则构建会失败：

```bash
./gradlew packageDist
```

产物在 `build/dist/`：macOS 是 `.dmg`，Windows 是 `.msi` 加免安装的 `.zip`（打 `.msi` 需要安装 WiX 5），Linux 是 `.deb` 加免安装的 `.tar.gz`（打 `.deb` 需要 `fakeroot`）。安装包内含 JCEF（Chromium 内核，从 Maven Central 获取），体积比不带窗口时大不少（macOS 的 dmg 约 260 MB）。安装包的版本号取 `build.gradle.kts` 里的项目版本，也可以用 `-PappVersion=1.2.3` 临时指定；版本号是 1～3 段数字，第一段为 1～255（macOS 不接受 0 开头）。`scripts/smoke-test.sh <启动器路径>` 可以检查打出来的程序是否带完整的 Chromium 内核、能否正常启动、单实例和退出；在 macOS 和 Windows 桌面上，`scripts/window-test.sh <启动器路径>` 还会检查应用窗口能打开，退出后 Chromium 子进程全部结束。

各平台的应用图标（`.icns`、`.ico`、`.png`）提交在 `packaging/icons/`，由 `frontend/public/favicon.svg` 生成；换图标时改这个 SVG，再在 macOS 上运行 `packaging/icons/generate.sh`（需要 Google Chrome 渲染 SVG），然后提交生成的文件。

发布由 GitHub Actions（`.github/workflows/release.yml`）完成：先把 `build.gradle.kts` 里的 `version` 改成要发布的版本，再推送对应的 `v1.2.3` 标签（标签和项目版本不一致时发布会失败），会在 macOS（Apple 芯片）、Windows、Linux 上分别测试、打包、跑冒烟测试（macOS 和 Windows 上还跑窗口测试），然后创建一个草稿 Release，检查无误后在 GitHub 上手动发布。每个 Pull Request 和在 Actions 页面手动运行时也会跑同样的测试、打包和冒烟测试，但只把安装包作为 workflow 产物上传，不发布。

## 开发模式

两个终端分别运行：

```bash
./gradlew bootRun --args='--spring.profiles.active=dev'
cd frontend && pnpm dev
```

前端开发服务器（`http://localhost:5173`）会把 `/api` 代理到后端。

## 同步

登录后会自动同步一次关注列表和分组。之后如果在 B 站网页或手机上改过分组、关注或取关了别人，请先点整理页右上角的「同步」再整理：移动、移出分组时会根据本地记录计算每个人的新分组，本地数据过期可能会覆盖你在 B 站上的改动。按钮旁会显示上次同步的时间。

## 后台任务

「任务」页可以发起长时间运行的后台任务：同步动态（`SYNC_FEED`，回溯天数默认 180）、查询投稿（`FETCH_UPLOADS`）、批量取关（`UNFOLLOW`）、导入关注（`FOLLOW_IMPORT`）。同一时间只运行一个任务，进度实时显示，可暂停、继续、取消；重启应用后任务可以续跑。

- 节奏：「普通」每次请求间隔随机 3～8 秒，「夜间」随机 30～90 秒。每次发起任务时选择，默认普通。
- 单次上限：关注和取关任务每次最多处理 100 人（可在设置中修改），超出部分留到下次。
- 设置页可以修改节奏、动态回溯天数、单次上限和风控冷却参数。为安全起见，请求间隔最短 2 秒，首次冷却至少 10 分钟，停止前允许的连续触发次数为 1～10。
- 逐人处理的任务（查询投稿、取关、导入关注）连续 5 人失败时会停止并标记失败，提示最后一次 B 站返回的原因。
- 夜间任务需要 Mac 保持开机：任务运行或等待风控冷却期间，程序会用 `caffeinate` 阻止睡眠；合上笔记本盖子仍然会睡眠，任务随之暂停。

## 导出与导入

- 导出为 `bili-follower/v1` JSON，包含关注列表、分组等本地数据。
- 导入支持两种格式：本工具导出的 `bili-follower/v1`，以及旧版 Python 工具导出的数组（每项含 `UID`、`用户名`）。文件最大 5 MB，最多 10 000 人。
- 导入的关注同样受单次上限限制，按任务分批执行；导入完成后请点「同步」，让本地数据与 B 站一致。

## 数据目录

数据保存在 `~/.bili-follower`（目录权限 700，文件权限 600），包含 SQLite 数据库和**登录 Cookie**。请勿分享或上传该目录。需要重置时直接删除整个目录即可（会同时退出登录）。

运行日志写在数据目录下的 `logs/bili-follower.log`（单个文件最大 10 MB，总共最多约 50 MB，旧日志按日期滚动压缩），记录任务状态变化、风控事件、动态流每页的获取情况以及逐人任务的结果，不包含 Cookie。修改了数据目录时日志也随之移动；也可以用 `--logging.file.name=/path/to/file.log` 单独指定。

## 安全说明

- 服务只绑定 `127.0.0.1`，不对局域网开放。
- 本地访问过滤器会拒绝 Host 不是 localhost/127.0.0.1 的请求、缺少 `X-Bili-Follower: 1` 头的非 GET 请求、来自其他站点的 Origin，以及浏览器标记为跨站（`Sec-Fetch-Site` 不是 `same-origin`/`none`）的请求。
- 所有接口（包括 GET）都要求 `X-Bili-Follower: 1` 头，前端每个请求都会带上；其他网站无法通过 `<img>`、链接等方式调用接口（例如轮询扫码状态、换绑账号）。静态页面不受此限制。
- 登录 Cookie 只保存在后端，不会发送给前端。

## 风控处理

- 对 B 站的请求串行发送，最小间隔 1 秒。
- 触发风控后进入冷却：冷却期间不会再请求 B 站。冷却时间初始 1 小时，每次连续触发翻倍（1、2、4、8 小时），最长 8 小时；连续成功 50 次后重新从 1 小时算起。初始冷却时长、最长冷却时长和停止前允许的连续触发次数可以在设置中修改。「请求过于频繁」（-799）同样按风控处理。页面顶部会显示剩余时间。
- 连续触发 5 次（可在设置中修改）后进入「已停止」状态，不再请求 B 站，直到在页面顶部的风控提示条上点「恢复」。建议至少等待数小时再恢复。
- 任务遇到风控时进入冷却，冷却结束后自动继续。若任务因风控停止（`STOPPED_RISK`），需先点「恢复」，再到任务页点该任务的「继续」。
- 冷却与停止状态会保存，重启应用不会清空。冷却期间继续请求很可能让 B 站加重风控。

## 免责声明

本项目是个人开发的非官方工具，与哔哩哔哩（bilibili）无任何关联，也未获得其授权或认可。工具调用的是 B 站未公开的网页接口，接口可能随时变化或失效。自动化操作（批量取关、批量关注等）可能触发 B 站风控，甚至导致账号受限，请自行评估风险并遵守 B 站用户协议。因使用本工具造成的任何损失，作者不承担责任。

## 许可证

[MIT](LICENSE)
