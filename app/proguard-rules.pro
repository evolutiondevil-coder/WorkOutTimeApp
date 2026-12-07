# Keep line numbers for readable crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ONNX Runtime's native library finds its Java classes, fields and methods by name.
-keep class ai.onnxruntime.** { *; }
