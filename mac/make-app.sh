#!/bin/bash
# 编译并打包 macOS arm64 免安装 .app（内置 JRE）。
# 在 Linux 交叉复刻 .app 目录；jpackage 不支持跨平台，这里按 FwTrans 同款结构手工拼装。
set -e
cd "$(dirname "$0")"

JDK=/home/user/toolchain/jdk-17.0.10+7
export PATH="$JDK/bin:$PATH"

APP="USBT Console.app"
VERSION="2.7.0"
JRE_DIR=$(ls -d build/jre/jdk-*-jre 2>/dev/null | head -1)

echo "[1/5] 编译 Java 源码"
rm -rf build/classes build/staging
mkdir -p build/classes build/staging
javac -encoding UTF-8 -cp "lib/jSerialComm.jar:lib/simplejavable-1.4.0.jar:lib/jsch-0.1.55.jar" -d build/classes $(find src -name "*.java")

echo "[2/5] 合并依赖打 fat jar"
cp -r build/classes/* build/staging/
( cd build/staging && jar xf ../../lib/jSerialComm.jar && jar xf ../../lib/simplejavable-1.4.0.jar && jar xf ../../lib/jsch-0.1.55.jar )
rm -f build/USBT-Console.jar
( cd build/staging && jar cfe ../USBT-Console.jar com.doubao.usbt.Main . )

echo "[2.5/5] 生成 macOS 应用图标（圆角 + 透明边距）"
python3 tools/make-icon.py

echo "[3/5] 拼装 .app"
rm -rf "build/$APP"
mkdir -p "build/$APP/Contents/MacOS" "build/$APP/Contents/Resources" "build/$APP/Contents/app"
cp build/Resources/AppIcon.icns "build/$APP/Contents/Resources/"
cp build/USBT-Console.jar "build/$APP/Contents/app/USBT-Console.jar"

echo "[4/5] 内置运行时"
if [ -z "$JRE_DIR" ] || [ ! -d "$JRE_DIR/Contents/Home" ]; then
  echo "缺少 macOS arm64 JRE，请先解压到 build/jre/"; exit 1
fi
mkdir -p "build/$APP/Contents/runtime/Contents"
cp -R "$JRE_DIR/Contents/Home" "build/$APP/Contents/runtime/Contents/Home"

cat > "build/$APP/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>CFBundleExecutable</key><string>USBT Console</string>
	<key>CFBundleIdentifier</key><string>com.doubao.usbtconsole</string>
	<key>CFBundleName</key><string>USBTConsole</string>
	<key>CFBundleDisplayName</key><string>USBT Console</string>
	<key>CFBundlePackageType</key><string>APPL</string>
	<key>CFBundleInfoDictionaryVersion</key><string>6.0</string>
	<key>CFBundleShortVersionString</key><string>$VERSION</string>
	<key>CFBundleVersion</key><string>1</string>
	<key>CFBundleIconFile</key><string>AppIcon</string>
	<key>LSMinimumSystemVersion</key><string>11.0</string>
	<key>LSApplicationCategoryType</key><string>public.app-category.utilities</string>
	<key>NSBluetoothAlwaysUsageDescription</key><string>用于扫描并连接 BLE 串口适配器（Nordic UART 等），把手机端的蓝牙终端接到这台 Mac</string>
	<key>NSBluetoothPeripheralUsageDescription</key><string>用于扫描并连接 BLE 串口适配器（Nordic UART 等）</string>
	<key>NSHighResolutionCapable</key><true/>
	<key>NSRequiresAquaSystemAppearance</key><false/>
</dict>
</plist>
PLIST

cat > "build/$APP/Contents/MacOS/USBT Console" <<LAUNCHER
#!/bin/sh
DIR="\$(cd "\$(dirname "\$0")/../.." && pwd)"
exec "\$DIR/Contents/runtime/Contents/Home/bin/java" \\
  -Xmx2g \\
  -Xdock:name="USBT Console" \\
  -Dapple.awt.application.icon="\$DIR/Contents/Resources/AppIcon.icns" \\
  -Dapple.awt.application.name="USBT Console" \\
  -Dapple.laf.useScreenMenuBar=true \\
  -Dsun.java2d.metal=true \\
  -Dsun.java2d.uiScale.enabled=true \\
  -jar "\$DIR/Contents/app/USBT-Console.jar"
LAUNCHER
chmod +x "build/$APP/Contents/MacOS/USBT Console"

echo "[5/5] 打 zip"
# 随包放一个一键放行脚本：去掉隔离属性后直接打开，免得到系统设置里手动点允许
cat > "build/首次打开.command" <<CMD
#!/bin/sh
DIR="\$(cd "\$(dirname "\$0")" && pwd)"
APP="\$DIR/USBT Console.app"
if [ ! -d "\$APP" ]; then
  echo "找不到 USBT Console.app，请确认它和本脚本在同一文件夹。"
  read -r _
  exit 1
fi
/usr/bin/xattr -dr com.apple.quarantine "\$APP" 2>/dev/null
open "\$APP"
CMD
chmod +x "build/首次打开.command"

rm -f USBT-Console-mac-arm64.zip
( cd build && zip -qr "../USBT-Console-mac-arm64.zip" "$APP" "首次打开.command" )
ls -lh USBT-Console-mac-arm64.zip
echo "完成：USBT-Console-mac-arm64.zip"
