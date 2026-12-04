# 端口被占用时的启动行为

## 1. 问题

用户在 macOS 上打开安装包后应用「闪退」：8080 端口被一个旧进程占着，Tomcat 绑定失败，Spring Boot 只在日志里写了一行原因，安装包没有终端，用户什么都看不到。（排查过程见 `2026-12-04-jcef-window-design.md` 第 1、7 节。）

## 2. 行为

- **没有设置 `server.port`（安装包和 `java -jar` 的默认情况）**：启动前先试 8080；被其他程序占用时，改用 8081–8099 中第一个空闲端口，都不空闲就让系统任选一个。日志写一行 warn 说明换了端口。页面、应用窗口和 `instance.url` 都跟随实际端口，用户不需要知道端口号。
  - 选连续区间而不是直接随机，是为了让端口尽量稳定：主题等设置存在页面的 `localStorage` 里，按端口区分。
- **用户设置了 `server.port`（命令行、环境变量 `SERVER_PORT`、开发配置）**：保持该端口，不擅自换。被占用时启动失败：日志照旧由 Spring Boot 的 `PortInUseFailureAnalyzer` 说明；有界面的启动方式（`bili-follower.ui` 不是 `none`，且 JVM 不是 headless，即安装包）再弹一个系统错误对话框，用户点「确定」后进程以退出码 1 结束。
  - 开发配置 `application-dev.yml` 显式设置 8080，因为 Vite 的 `/api` 代理固定指向 8080，悄悄换端口只会让前端连不上。
- **同一个应用的第二次启动不受影响**：端口检查（`ServerPortChooser`）依赖实例锁（`@DependsOn("instanceLock")`），所以第二次启动先在 `InstanceLock` 处发现已有实例、通知它显示窗口并安静退出，不会走到端口检查，也不会弹端口占用的对话框。只有与本应用无关的程序（或另一个数据目录的副本）占着端口时才触发上述行为。

## 3. 实现

- `config/ServerPortChooser`：`WebServerFactoryCustomizer`，在 Tomcat 绑定端口之前用与 Tomcat 相同的方式（`ServerSocketChannel` 绑定 `server.address`）探测端口，然后设置端口或抛 `PortInUseException`。探测与真正绑定之间端口被抢走的极少情况，Tomcat 自己会抛同样的异常，走同一条报告路径。
- `BiliFollowerApplication.main`：启动失败的原因链里有 `PortInUseException` 时，由 `component/ui/PortInUseNotice` 弹出对话框（Swing `JOptionPane`），然后 `exitProcess(1)`。
- `application.yml` 不再写 `server.port`，以便区分「默认」与「用户设置」。

## 4. 不做

- 不查找、不结束占用端口的进程（那是用户的进程）。对话框只说明原因和处理办法。
- 不在页面里提示「端口已更换」：窗口模式下用户看不到端口，浏览器模式下地址栏已经显示实际端口。
