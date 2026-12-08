# Consumer ProGuard rules for :editor.
#
# The Maker is reflection-light: scenes, prefabs and components are rebuilt from
# explicit type names in project JSON, so game data needs no keep rules. These
# entries protect the surface an app talks to when it hosts the editor.

-keep class com.pix2d.editor.EditorActivity { public *; }
-keep class com.pix2d.editor.SceneSwitcher { public *; }

# Components and scripts are instantiated by name from the inspector/runtime;
# keep their no-arg constructors reachable when minification is enabled.
-keepclassmembers class * extends com.pix2d.engine.ecs.Component {
    public <init>();
}
-keepclassmembers class * extends com.pix2d.engine.scripting.GameScript {
    public <init>();
}

-dontwarn org.json.**
