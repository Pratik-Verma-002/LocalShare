-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class app.cwp.localshare.** { *; }
-keepclassmembers class app.cwp.localshare.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
