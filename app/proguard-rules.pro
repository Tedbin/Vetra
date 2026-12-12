# App-level R8 Full Mode rules
-keep class dev.tedbin.vetra.VetraAppComponentFactory { *; }
-keep class dev.tedbin.vetra.VetraApplication { *; }
-keep class dev.tedbin.vetra.VetraAttachmentProvider { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod
