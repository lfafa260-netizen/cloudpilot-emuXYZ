# Native methods are resolved by name from libcpemu.so/libuarm.so; keep the
# bridge class and OkHttp (used for the proxy WebSocket) intact.
-keep class net.cloudpilotemu.android.NativeBridge { *; }
-keep class net.cloudpilotemu.android.NativeBridge$Companion { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
