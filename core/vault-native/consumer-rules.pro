# Keep JNA runtime reflection annotations & native library mappings under R8 Full Mode
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure {
    public <fields>;
    public <init>(...);
}

# Keep UniFFI generated Kotlin FFI bindings, callbacks, structs, and error classes
-keep class uniffi.vetra_core.** { *; }
-keep interface uniffi.vetra_core.** { *; }

-dontwarn java.awt.**
-dontwarn com.sun.jna.**
