# 1. WireGuard Android Tunnel ライブラリ（JNI / ネイティブ連携メソッドの保護）
-keep class com.wireguard.** { *; }
-dontwarn com.wireguard.**

# 2. ネイティブメソッド（C/Go言語から呼び出されるJava/Kotlinメソッド）を難読化しない
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# 3. アプリ内のデータクラス（TrustedWifi, TunnelProfile 等）のプロパティ名を保護
-keep class com.suemunek.wireguardconnect.TrustedWifi { *; }
-keep class com.suemunek.wireguardconnect.TunnelProfile { *; }

# AndroidX Startup / Tracing のクラッシュ防止（Android 9等での NoClassDefFoundError 対策）
-keep class androidx.tracing.** { *; }
-keep class androidx.startup.** { *; }
-dontwarn androidx.tracing.**
-dontwarn androidx.startup.**

# 自分のアプリ内のクラス・メソッド・コールバックをすべて保護（Debug版と同じ安定性を確保）
-keep class com.suemunek.wireguardconnect.** { *; }
-keepclassmembers class com.suemunek.wireguardconnect.** { *; }

