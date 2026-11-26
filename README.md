# SysControl — 局域网一键远程关机

两台电脑(Windows / macOS)各跑一个 Flask 关机 Agent,安卓 App 发带 Token 的 HTTP 请求触发关机。纯局域网、免费、可控。

```
   安卓 App（遥控器）                被控端
  ┌────────────────┐        POST /shutdown (X-Token)
  │ 设备列表        │ ─────────────────────────►  Win Agent :5000
  │ [Win][Mac]      │ ─────────────────────────►  Mac Agent :5000
  │ [一键全部关机]   │        GET /health ◄───────   (在线状态)
  └────────────────┘
```

## 目录

```
SysControl/
├── shutdown-agent/          # 关机 Agent（Win/Mac 通用，一份代码）
│   ├── agent.py
│   ├── config.json          # 每台一份，token 各不相同
│   ├── requirements.txt
│   ├── start_mac.sh         # Mac 一键安装（venv + LaunchAgent + sudo 检查）
│   ├── com.shutdownagent.agent.plist
│   └── install_win.bat      # Win 一键安装（依赖 + 开机自启 + 防火墙规则）
└── android-app/             # 安卓遥控器（Kotlin + Compose）
    └── app/src/main/java/com/example/syscontrol/
        ├── MainActivity.kt
        ├── data/            # Device / DeviceStore(加密存储) / ShutdownClient(OkHttp)
        ├── net/             # NsdDiscovery（mDNS 扫描 _shutdown._tcp）
        └── ui/              # DeviceScreen / AddDeviceDialog / DeviceViewModel
```

## Agent 接口

| 路由 | 方法 | 鉴权 | 说明 |
|---|---|---|---|
| `/shutdown` | POST | Token(`X-Token`) + IP 白名单 | 调度关机(先返回 200,延迟后再执行) |
| `/health` | GET | IP 白名单(可选加 Token) | 返回主机名/平台/版本,App 用于在线探测 |

行为要点:
- **先应答后关机**:`shutdown_delay_seconds`(默认 1s)保证 HTTP 200 已送达。App 端**不要**以"连接被断开"判断失败。
- **幂等**:重复 `/shutdown` 返回 `already shutting down`,不会重复触发。
- **Token 即配对密码**:电脑端在 config.json 设一个好记的 ASCII 密码,手机端配对时输入一次即永久保存。内置**防爆破限速**:同一 IP 60 秒内鉴权失败 5 次即拒绝 60 秒(429)。非 ASCII(如中文)会因 HTTP 头 ISO-8859-1 编码失效,勿用。
- Windows 关机命令 `shutdown /s /t 0`,`force_close_apps: true` 追加 `/f`(强制关应用,有丢数据风险)。
- macOS 关机命令 `sudo -n /sbin/shutdown -h now`,`-n` 不等待密码:未配 NOPASSWD 会立即失败,见下文。

## 部署:macOS 被控端

1. **免密 sudo(Mac 端唯一额外前提)**:

   ```bash
   sudo visudo -f /etc/sudoers.d/shutdown-agent
   # 内容(把 youruser 换成运行 Agent 的用户):
   youruser ALL=(ALL) NOPASSWD: /sbin/shutdown
   ```

   不熟悉 vi 的话用这条等价的一行命令(会要求输入 Mac 登录密码):

   ```bash
   echo "$(whoami) ALL=(ALL) NOPASSWD: /sbin/shutdown" | sudo tee /etc/sudoers.d/shutdown-agent >/dev/null && sudo chmod 440 /etc/sudoers.d/shutdown-agent
   ```

   没配这一步时的表现:Agent **不会再假装成功**——`/shutdown` 直接返回 503 和上面这条提示,`/health` 里 `shutdown_ready` 为 `false`(App 上显示为 `HTTP 503`)。

   不要把 Agent 整体以 root 跑(HTTP 服务暴露 root 风险太大);`osascript` 方案在 LaunchAgent 无 GUI 会话时会失败,不采用。

2. **一键安装**:

   ```bash
   cd shutdown-agent
   ./start_mac.sh        # 首次运行生成 config.json → 编辑 token → 再跑一次
   ```

   脚本自动:建 venv、装依赖、渲染 plist(替换实际路径)、launchctl load。

3. **防火墙**:系统设置 → 网络 → 防火墙 → 允许 `python`(venv 内)接收传入连接。
4. **验证**:`curl http://127.0.0.1:5000/health` 返回 JSON 即成功。

## 部署:Linux / 飞牛OS NAS 被控端

1. 把 `shutdown-agent` 文件夹拷到 NAS 上(**不要拷 `.venv`**,venv 不可跨平台)。
2. 运行 `./start_linux.sh`:自动装 python3-venv、重建 venv、装依赖、配 systemd 开机自启(`systemctl enable --now shutdown-agent`)。
3. 免密 sudo 与 Mac 相同:`echo "$(whoami) ALL=(ALL) NOPASSWD: /sbin/shutdown" | sudo tee /etc/sudoers.d/shutdown-agent >/dev/null && sudo chmod 440 /etc/sudoers.d/shutdown-agent`。
4. `agent.py` 在 Linux 上同样走 `sudo -n /sbin/shutdown -h now`(代码里 macOS/Linux 同一分支),无需改动。
5. 日志用 `journalctl -u shutdown-agent -f` 看。

## 部署:Windows 被控端

1. 装 Python 3(python.org,勾选 *Add Python to PATH*)。
2. 双击 **以管理员身份运行** `install_win.bat`:装依赖、往 `shell:startup` 放 `pythonw agent.py` 快捷方式、添加防火墙入站规则(仅专用网络)。
3. 首次会生成 `config.json`,**编辑 token** 后注销重登(或手动跑一次 `pythonw agent.py`)。
4. 注意:用普通用户运行即可(`shutdown` 命令普通用户可执行),**不要**用 SYSTEM/Scheduled Task 的 SYSTEM 账户——Session 0 里 `shutdown` 行为不一致。

## 部署:安卓遥控器

1. Android Studio 打开 `android-app/`(需 JDK 17;minSdk 33)。
2. 运行到手机。手机与被控电脑连**同一个局域网**(同一 WiFi/子网)。
3. 两种添加设备方式:
   - **扫描设备**:自动浏览 `_shutdown._tcp`,点发现结果填 token 配对;
   - **手动 +**:填名称/系统/IP/端口/token(mDNS 不可用时的兜底,如路由器开了 AP 隔离或跨 VLAN)。
4. 卡片上绿点 = `/health` 在线(每 5s 轮询);大号「关机」按钮单机执行;顶部「一键全部关机」并发请求所有在线设备,单台失败不影响其他,每台超时 3s。
5. token 存 `EncryptedSharedPreferences`(AES-256-GCM),不落明文。

## config.json 字段

| 字段 | 默认 | 说明 |
|---|---|---|
| `token` | — | **必改**。这就是配对密码:设成好记的 ASCII 短密码(建议 ≥8 位,不易被猜),每台可相同或不同 |
| `host` / `port` | `0.0.0.0` / `5000` | 仅监听局域网,勿做端口映射。**macOS 坑**:5000 常被「隔空播放接收器」占用(报 `Address already in use`),换端口如 `5090`,或在系统设置关闭隔空播放 |
| `allow_networks` | RFC1918 + 127.0.0.1 | CIDR 白名单,按你的网段收窄,如 `["192.168.1.0/24"]` |
| `force_close_apps` | `false` | Win 专用 `/f`;不加 `/f` 时有未保存文档的应用可能阻止关机 |
| `shutdown_delay_seconds` | `1` | 应答与关机之间的缓冲 |
| `enable_mdns` | `true` | 关闭后 App 只能手动添加 |
| `health_requires_token` | `false` | 严格模式:/health 也要 token |

## 安全提醒

- IP 白名单只是纵深防御,**不能替代** Token 鉴权;同网段设备仍可访问 `/health`(信息泄露面很小:主机名/平台)。
- 只在可信局域网用;勿在 Agent 上做公网端口映射,需要远程时走 WireGuard/Tailscale 再访问。
- 路由器给两台电脑做静态 IP 绑定,避免 IP 漂移导致白名单误伤。
- Windows 上 `shutdown /s /t 0` 不加 `/f` 时,有未保存文档的应用可能阻止关机;要"必关"开 `force_close_apps` 并接受丢数据风险。
- 生产可选:`waitress` 替换 Flask 内置服务器(Windows 更稳):`pip install waitress`,`serve(app, host=..., port=...)`。

## 已验证

- `agent.py` 离线测试通过(/health 与 /shutdown 的 token/IP 双因子、401/403 顺序、调度命令正确、重复请求幂等,关机命令打桩不真关)。
- Android 工程 `assembleDebug` 编译通过并产出 `app-debug.apk`(minSdk 33 / targetSdk 35,共 26MB,含 Compose 调试依赖);装机行为尚未实测。

### 本机构建环境(供参考)

- JDK 17:`~/Library/Java/JavaVirtualMachines/jdk-17.0.21.1+2/Contents/Home`(系统另有 JDK 26,构建需指定 17)
- Android SDK:`~/Library/Android/sdk`(cmdline-tools 安装,platform-35 + build-tools 34/35)
- Gradle 8.9:`~/tools/gradle-8.9`;工程已生成 wrapper,构建命令:

  ```bash
  export JAVA_HOME="$HOME/Library/Java/JavaVirtualMachines/jdk-17.0.21.1+2/Contents/Home"
  cd android-app && ./gradlew :app:assembleDebug
  ```
