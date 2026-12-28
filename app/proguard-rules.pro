-keep class app.shizutalk.shell.CaptureService { *; }
-keep class app.shizutalk.shell.** { *; }

-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class com.google.mlkit.genai.** { *; }
