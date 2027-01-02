# USBT Console（macOS arm64 桌面版）

Android 版 USBT Console 的桌面移植，界面 Java Swing，内置 Temurin 17 aarch64 JRE，免安装、不要求用户另装 Java。

## 功能（与 Android 版对齐）

- **终端收发**：串口文本收发、可选中复制、功能键条（Tab / Esc / Ctrl / 方向键 / 回车 / 退格）；输入框直接按 **Ctrl+字母** 即发对应控制字符（Ctrl+C=0x03、Ctrl+D=0x04、Ctrl+Z=0x1A、Ctrl+A=0x01、Ctrl+E=0x05…，Ctrl+[=ESC），无需先点屏幕上的 Ctrl；屏幕 Ctrl 按钮作为备用，点按后下一个字母转控制字符并自动松开。
- **快捷命令**：按厂商分组（华为 / 华三 / 思科 / 山石 / 飞塔 / PA），预置命令与关闭分屏；点按下发；右键编辑、上移、下移、导出这条、删除、单独切换「发送前确认」；可开关「发送命令后自动回车」；一条命令内多行依次下发（间隔 450ms）。
  - 编辑弹窗一条命令一个框：可「再加一条命令」，可按住左侧圆点上下拖着重排，可「批量粘贴」从聊天记录里粘一堆命令自动拆成一行一条（已有内容会先确认覆盖）。
  - 每条命令可开「发送前确认」：点下去先弹出蓝色序号 + 逐行预览的确认卡，点「确认发送」才真正下发；开关状态存在 `qc` 第 4 个字段（`1`/`0`），与安卓版同一份格式。
  - 本轮面板里发过的命令，卡片名称变蓝做标记（关掉面板重开就清空）。
  - 导出 / 导入走 JSON（`{"app","type","version","commands":[{vendor,name,lines,confirm}]}`），与安卓版互通；支持导出到文件、导出单条、复制 JSON 到剪贴板，导入既认 JSON 也认旧的文本格式和安卓原始分隔串。
- **账号密码**：本机保存账号槽位，可发送用户名 / 密码 / 整套；可保存、重命名、删除。
- **日志**：自动记录会话（连接后开始，断开归档）与手动保存分开，各限 100 份；可查看、另存、删除；被杀进程留下的孤儿日志下次打开自动补录。
- **设置**：编码（UTF-8 / GBK）、结尾符（无 / CR / LF / CRLF）、校验（不加 / CRC16 Modbus 小端 / CCITT 大端）、本地回显（接管本行）、自动记录、未连接提示、字号。
- **会话侧栏**：左侧保存串口 / SSH / Telnet / BLE 档案，双击连接，右键改属性（波特率、主机、端口、账号、私钥等）或删除、复制、粘贴；支持文件夹分组，可折叠 / 展开，会话可拖到文件夹或根目录，也可右键「移动到…」；文件夹可新建、重命名、删除（内部会话移回根目录）；每条会话之间有分隔线。
- **网络链路**：SSH（JSch，密码或私钥文件，可填私钥口令）与 Telnet（裸 Socket，本地一律拒绝 Telnet 协商序列）。
- **文件服务器**：内置 FTP（被动模式、匿名免密、可选共享目录，支持 LIST/RETR/STOR/CWD 等）与 TFTP（RRQ/WRQ 收发，共享目录越界校验）；在「文件服务器」面板里选目录、起停并查看本机地址与端口。
- **链路**：USB 串口（jSerialComm，内置 macOS aarch64 原生库）与 BLE（SimpleJavaBLE，CoreBluetooth 后端，内置 macOS aarch64 原生库）。BLE 扫描周边设备，按 Nordic UART（6E400001…）优先识别收发通道，找不到则在服务里自动挑成对的写 / 通知特征值；通知退化为指示（indicate）订阅；写按 MTU 分片、无应答优先。

## 变更记录

- **2.7.0** — 左侧会话侧栏（档案持久化、双击连接、右键属性/删除/复制/粘贴/移动到文件夹、新建菜单）；文件夹分组可折叠、新建、重命名、删除，会话可拖拽或菜单移动；串口 / BLE / SSH / Telnet 一旦连接即自动存入左侧列表，按设备身份去重；设置里可隐藏顶部连接工具栏（端口/速率/连接/BLE）；新增 SSH（密码/私钥）与 Telnet 客户端；内置 FTP（被动匿名）与 TFTP 服务器，可选共享目录；网络连接框、文件服务器面板、会话属性编辑框；弹窗正文可滚动、标签左对齐。
- **2.6.5** — 重制应用图标——圆角 squircle 透明边角并内缩边距，修 Dock 里图标偏大偏方。
- **2.0.1** — 修复 2.0.0 界面重构时丢失的自动记录写入：现在设备输出从会话第一个字节起就写进日志，本地发送的命令以 `‹` 前缀一并记录；缓冲区每 1.2 秒落盘，进程被杀也不丢开头；只有文件头没有正文的空会话不再生成空记录。
- **2.0.0** — 界面重构为全自绘深色 UI。

## 使用

1. 解压 `USBT-Console-mac-arm64.zip`，得到 `USBT Console.app` 和 `首次打开.command`。
2. 首次打开：双击 `首次打开.command` 自动去掉隔离属性并启动（免得到系统设置里手动允许）；也可右键图标 → 打开，或终端执行 `xattr -dr com.apple.quarantine "USBT Console.app"`。
3. 顶部选串口、波特率 → 连接；设备插上线后点 ↻ 刷新串口列表。

## 数据存放

本机配置与日志在：

```
~/Library/Application Support/USBT Console/
├── prefs.properties      # 编码 / 结尾符 / 校验 / 快捷命令 / 账号 / 日志索引等
└── logs/                 # 自动与手动保存的会话文本
```

键名与存储格式沿用 Android 版（`qc` / `qpl` / `logidx` / `qcEnter` / `autolog` 等），可直接对照迁移。

## 本地编译（任意平台）

```bash
javac -encoding UTF-8 -cp "lib/jSerialComm.jar:lib/simplejavable-1.4.0.jar:lib/jsch-0.1.55.jar" -d build/classes $(find src -name "*.java")
java -cp "build/classes:lib/jSerialComm.jar:lib/simplejavable-1.4.0.jar:lib/jsch-0.1.55.jar" com.doubao.usbt.Main
```

## 打包 arm64 .app

`jpackage` 不支持跨平台打包，这里按 FwTrans 同款结构手工拼装 `.app`：内置 macOS aarch64 JRE 运行时、fat jar（含 jSerialComm 原生库）、Info.plist 与启动脚本。

```bash
# 先把 macOS aarch64 JRE 解压到 build/jre/ 下（含 Contents/Home）
bash make-app.sh
# 产物：USBT-Console-mac-arm64.zip
```

JRE 来源：Eclipse Temurin 17，`api.adoptium.net/v3/binary/latest/17/ga/mac/aarch64/jre/hotspot/normal/eclipse`。

## 已知限制

- 仅适配 Apple Silicon（arm64）；x86_64 Mac 需换 x64 JRE 与对应原生库重打。
- 未签名、未公证，首次打开需手动放行；macOS 首次使用 BLE 会弹出蓝牙权限请求，需允许。
- SimpleJavaBLE 1.4.0 要求 macOS 15 及以上。
- BLE 通道自动识别覆盖标准 Nordic UART 与常见成对特征值；非标通道若连不上，需在设备侧确认特征值属性。
- Swing 界面为桌面端重排，未逐像素复刻 Android 弹层样式。
- SSH / Telnet / FTP / TFTP 尚未在真机网络设备上实测；JSch 0.1.55 内置 RSA/DSA/ECDSA 私钥，ED25519 私钥需另引 BC。
- 多会话：多条链路可并行在线、各占独立标签页，自动记录按会话分文件；手动记录与查找当前只作用于活动标签。
