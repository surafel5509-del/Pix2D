# Consumer ProGuard rules applied to any app that depends on :engine.
#
# Pix2D reconstructs scenes, prefabs and components from explicit type names in
# JSON rather than reflective class lookup, so no keep rules are needed for game
# data. These entries protect the runtime surface that apps talk to directly.

-keep class com.pix2d.engine.core.Engine { public *; }
-keep class com.pix2d.engine.core.RuntimeContract { public *; }
-keep class com.pix2d.engine.core.BuildInfo { public *; }
-keep class com.pix2d.engine.scene.Scene { public *; }
-keep class com.pix2d.engine.scene.SceneManager { public *; }
-keep class com.pix2d.engine.scripting.GameScript { public protected *; }
-keep class com.pix2d.engine.scripting.ScriptRegistry { public *; }

# Scripts and components are instantiated by the editor/engine; keep their
# no-arg constructors reachable.
-keepclassmembers class * extends com.pix2d.engine.ecs.Component {
    public <init>();
}
-keepclassmembers class * extends com.pix2d.engine.scripting.GameScript {
    public <init>();
}

# org.json is part of the Android platform; silence shrinker warnings when the
# engine's JSON helpers are referenced from reflective contexts.
-dontwarn org.json.**
