# Pix2D consumer rules.
#
# The engine and Maker are reflection-light by design: components, scenes and
# prefabs are reconstructed from explicit type names in JSON rather than by
# reflective class lookup, so no keep rules are required for game data.
#
# Keep the public entry points that the Android framework instantiates.

-keep class com.pix2d.app.MainActivity { *; }
-keep class com.pix2d.app.PlayerActivity { *; }
-keep class com.pix2d.editor.EditorActivity { *; }

# Scripts are bound by name from the editor; keep their public API intact.
-keep class com.pix2d.engine.scripting.** { public *; }

# Engine runtime surface referenced from the editor overlay bridge.
-keep class com.pix2d.engine.core.Engine { public *; }
-keep class com.pix2d.engine.scene.Scene { public *; }

# Standard Android/JSON behaviour.
-keepclassmembers class * implements java.io.Serializable { *; }
-dontwarn org.json.**
