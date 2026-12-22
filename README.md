# USBT Console

串口 / BLE 终端工具，包含 Android 与 macOS 两个客户端，核心编解码与命令/账号/日志逻辑对齐。

## 目录

- `android/` — Android 版：BLE（Nordic UART 优先识别收发通道）+ USB 串口，手写 `aapt2 / javac / d8` 构建，无 Gradle。
- `mac/` — macOS arm64 桌面版：Java Swing，内置 Temurin 17 运行时；串口用 jSerialComm，BLE 用 SimpleJavaBLE（CoreBluetooth）。

## 构建

### Android

```bash
cd android
bash build.sh
```

依赖：JDK 17、Android SDK build-tools 34、platform android-34。产物在 `build/app-debug.apk`。

### macOS

```bash
cd mac
# 先把 macOS aarch64 JRE 解压到 build/jre/ 下（含 Contents/Home）
bash make-app.sh
```

产物 `USBT-Console-mac-arm64.zip`，详见 `mac/README.md`。

## OTA（后续接入）

更新产物走 GitHub Releases / 清单下发：清单里记录 `versionCode / versionName / 下载地址 / sha256 / 更新说明`，客户端启动后比对本地版本，有新版再下载安装。仓库只存源码，二进制产物不进 git。

## 说明

- Android 包名 `com.doubao.bleterm`；mac 包标识 `com.doubao.usbtconsole`。
- 配置与日志存本机：Android 在应用私有目录，mac 在 `~/Library/Application Support/USBT Console/`。
