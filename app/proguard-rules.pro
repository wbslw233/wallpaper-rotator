# 自己的代码不参与混淆裁剪，降低 R8 误伤风险
-keep class com.rotato.wallpaper.** { *; }

# 反射读取系统属性，防止被裁掉
-keep class android.os.SystemProperties { *; }
-dontwarn org.json.**
