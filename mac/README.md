# USBT Console（macOS arm64 桌面版）

Android 版 USBT Console 的桌面移植，界面 Java Swing，内置 Temurin 17 aarch64 JRE，免安装、不要求用户另装 Java。

## 功能（与 Android 版对齐）

- **终端收发**：串口文本收发、可选中复制、功能键条（Tab / Esc / Ctrl / 方向键 / 回车 / 退格）；输入框直接按 **Ctrl+字母** 即发对应控制字符（Ctrl+C=0x03、Ctrl+D=0x04、Ctrl+Z=0x1A、Ctrl+A=0x01、Ctrl+E=0x05…，Ctrl+[=ESC），无需先点屏幕上的 Ctrl；屏幕 Ctrl 按钮作为备用，点按后下一个字母转控制字符并自动松开。
- **快捷命令**：按厂商分组（华为 / 华三 / 思科 / 山石 / 飞塔 / PA），预置命令与关闭分屏；点按下发；右键编辑、删除、上移、下移、新增；可开关「发送命令后自动回车」；一条命令内多行依次下发（间隔 450ms）。
- **账号密码**：本机保存账号槽位，可发送用户名 / 密码 / 整套；可保存、重命名、删除。
- **日志**：自动记录会话（连接后开始，断开归档）与手动保存分开，各限 100 份；可查看、另存、删除；被杀进程留下的孤儿日志下次打开自动补录。
- **设置**：编码（UTF-8 / GBK）、结尾符（无 / CR / LF / CRLF）、校验（不加 / CRC16 Modbus 小端 / CCITT 大端）、本地回显（接管本行）、自动记录、未连接提示、字号。
- **链路**：USB 串口（jSerialComm，内置 macOS aarch64 原生库）与 BLE（SimpleJavaBLE，CoreBluetooth 后端，内置 macOS aarch64 原生库）。BLE 扫描周边设备，按 Nordic UART（6E400001…）优先识别收发通道，找不到则在服务里自动挑成对的写 / 通知特征值；通知退化为指示（indicate）订阅；写按 MTU 分片、无应答优先。

## 界面

v2.0 起整套 UI 改为 **Java Swing 全自绘**（`src/com/doubao/usbt/ui/`）：不依赖系统 LAF 绘制控件，Mac 与 Linux 渲染一致。

- 深色主题：`Ui.installTheme()` 装 Metal + 自定义 `MetalTheme`，连 `JOptionPane` / 文件选择器 / 弹出菜单也是深色；标题栏通过 `NSRequiresAquaSystemAppearance=false` + `NSAppearanceNameDarkAqua` 强制深色。
- 自绘组件：按钮（主 / 描边 / 浅底 / 危险 / 纯文字）、输入框、密码框、下拉、开关、状态胶囊、卡片、键帽、弹窗基类 `Sheet`、浮层提示 `Toast`。
- 布局：主窗口为「品牌栏 + 状态胶囊 + 工具入口 / 连接卡片 / 终端卡片 / 快捷键与输入行」，弹窗统一标题 + 内容 + 底部按钮三段式。
- 字体：`PingFang SC` / `SF Mono` 优先，逐级回退到 `Dialog` / `Monospaced`。

## 使用

1. 解压 `USBT-Console-mac-arm64.zip`，得到 `USBT Console.app`。
2. 首次打开：未做代码签名，右键图标 → 打开（或终端执行 `xattr -c "USBT Console.app"`），再双击运行。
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
javac -encoding UTF-8 -cp "lib/jSerialComm.jar:lib/simplejavable-1.4.0.jar" -d build/classes $(find src -name "*.java")
java -cp "build/classes:lib/jSerialComm.jar:lib/simplejavable-1.4.0.jar" com.doubao.usbt.Main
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
