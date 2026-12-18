-printmapping proguard/mapping.txt

-keepattributes SourceFile,LineNumberTable

-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
}

-dontwarn java.lang.invoke.*
-dontwarn com.squareup.okhttp.**

-keep public class * extends com.google.protobuf.GeneratedMessageLite { *; }

# Glance instantiates widget callbacks by name through their no-arg constructors.
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
