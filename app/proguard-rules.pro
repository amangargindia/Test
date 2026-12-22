# Release builds go through R8: code nobody uses is left out (the icon library alone is thousands of classes) and the
# rest is made faster, which matters most for Compose. Nothing is renamed: crash reports stay readable, and the names
# that are stored on the phone (background work, alarms, widgets, saved screens) are the same in every version.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*

# The app's own classes stay whole. They are reached from the manifest, from JSON and from C++ by name.
-keep class app.focusproject.** { *; }
# Makes a PDF of a web page. It has to live in Android's own package to get at the printer's callbacks.
-keep class android.print.PdfFile** { *; }

# Natural voices: their C++ side reads these classes, fields and methods by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Maths: LaTeX commands are looked up and called by name.
-keep class ru.noties.jlatexmath.** { *; }
-keep class org.scilab.forge.jlatexmath.** { *; }
