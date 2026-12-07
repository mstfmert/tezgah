# kotlinx.serialization keeps its generated serializers through its own consumer rules.
# Ktor and OkHttp reference optional classes that are not on Android.
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn io.netty.**
# The Play Review KTX extensions are compiled against a Play services annotation that is not shipped at runtime.
-dontwarn com.google.android.gms.common.annotation.NoNullnessRewrite
