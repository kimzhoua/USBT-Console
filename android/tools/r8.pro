# R8 混淆规则
# 只保住「清单里写死的类名 + 系统反射要的无参构造」，其余成员名一律混淆。
# 这样 onCreate / onResume 这类系统回调仍在（R8 不会删父类方法的重写），
# 但项目自己的 showQuickSheet / fillLogSheet 这些名字会变成 a/b/c。
-keep class com.doubao.bleterm.MainActivity { <init>(); }
-keep class com.doubao.bleterm.TerminalActivity { <init>(); }
# 清单里注册的 ContentProvider 也是靠名字反射创建的
-keep class com.doubao.bleterm.ota.ApkProvider { <init>(); }

# 非入口类塞进无名根包，反编译出来就是一串 a、b、c，看不出模块结构
-repackageclasses ''
-allowaccessmodification

# 去掉源码文件名，异常堆栈里不再出现 .java 文件名
-renamesourcefileattribute x

-dontwarn **
