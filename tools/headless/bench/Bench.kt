package bench

import com.pix2d.engine.animation.AnimationClip
import com.pix2d.engine.animation.AnimationFrame
import com.pix2d.engine.animation.Tween
import com.pix2d.engine.components.BoxCollider2D
import com.pix2d.engine.components.CircleCollider2D
import com.pix2d.engine.components.RigidBody2D
import com.pix2d.engine.components.SpriteRenderer
import com.pix2d.engine.components.Transform
import com.pix2d.engine.core.Engine
import com.pix2d.engine.core.Time
import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.MathUtils
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2
import com.pix2d.engine.physics.PhysicsWorld
import com.pix2d.engine.scene.Scene
import com.pix2d.engine.scripting.HealthScript
import com.pix2d.engine.scripting.ScriptHolder as Holder
import org.json.JSONObject
import java.io.File

/**
 * Pix2D headless test bench.
 *
 * Runs the engine's device-independent layers (math, ECS, physics, scenes,
 * animation, scripting) on a plain JVM so behaviour is verified rather than
 * merely compiled. Exit code is non-zero when any check fails.
 */
private var passed = 0
private var failed = 0
private val failures = mutableListOf<String>()

private fun check(name: String, condition: Boolean, detail: String = "") {
    if (condition) {
        passed++
    } else {
        failed++
        failures.add(if (detail.isBlank()) name else "$name — $detail")
    }
}

private fun checkNear(name: String, actual: Float, expected: Float, tolerance: Float = 0.001f) =
    check(name, kotlin.math.abs(actual - expected) <= tolerance, "expected $expected, got $actual")

private fun group(name: String) { println("\n▸ $name") }

fun main() {
    testMath()
    testEcs()
    testPhysics()
    testSceneSerialization()
    testPrefabs()
    testAnimation()
    testScripting()
    testScenesAndTemplates()
    testMutationSafety()
    testTemplates()
    testFrameResilience()
    testProjectFolders()
    testAuthoringVisibility()
    testJsonCompatibility()

    println("\n" + "=".repeat(64))
    println("PASSED $passed   FAILED $failed")
    if (failed > 0) {
        println("\nFailures:")
        failures.forEach { println("  ✗ $it") }
        kotlin.system.exitProcess(1)
    }
    println("All engine behaviour checks passed.")
}

// ------------------------------------------------------------------ math

private fun testMath() {
    group("Math: vectors, rects, easing, determinism")

    val a = Vec2(3f, 4f)
    checkNear("magnitude", a.length(), 5f)
    checkNear("normalized length", a.normalized().length(), 1f)
    checkNear("dot", Vec2(1f, 0f).dot(Vec2(0f, 1f)), 0f)
    checkNear("lerp midpoint", Vec2.ZERO.lerp(Vec2(10f, 10f), 0.5f).x, 5f)
    checkNear("rotate 90deg x", Vec2(1f, 0f).rotate(90f).x, 0f, 0.002f)
    checkNear("rotate 90deg y", Vec2(1f, 0f).rotate(90f).y, 1f, 0.002f)
    checkNear("distance", Vec2(0f, 0f).distance(Vec2(3f, 4f)), 5f)

    val rect = Rect(0f, 0f, 10f, 10f)
    check("rect contains point", rect.contains(Vec2(5f, 5f)))
    check("rect rejects outside", !rect.contains(Vec2(15f, 5f)))
    check("rect overlaps", rect.intersects(Rect(5f, 5f, 10f, 10f)))
    check("rect no overlap", !rect.intersects(Rect(20f, 20f, 2f, 2f)))

    val samples = (1..200).map { MathUtils.random(0f, 1f) }
    check("random stays in range", samples.all { it in 0f..1f })
    check("random produces variety", samples.distinct().size > 50, "distinct=${samples.distinct().size}")
    val ints = (1..200).map { MathUtils.randomInt(1, 4) }
    check("randomInt stays within bounds", ints.all { it in 1..4 }, "values=${ints.distinct()}")
    check("randomInt covers its range", ints.distinct().size >= 3, "values=${ints.distinct()}")

    for (i in 0..10) {
        val t = i / 10f
        val v = com.pix2d.engine.math.AnimationEasing.apply(com.pix2d.engine.math.AnimationEasing.EASE_IN_OUT, t)
        check("ease in-out bounded at $t", v in -0.001f..1.001f, "got $v")
    }
    checkNear("ease start", com.pix2d.engine.math.AnimationEasing.apply(com.pix2d.engine.math.AnimationEasing.EASE_IN_OUT, 0f), 0f)
    checkNear("ease end", com.pix2d.engine.math.AnimationEasing.apply(com.pix2d.engine.math.AnimationEasing.EASE_IN_OUT, 1f), 1f)
}

// ------------------------------------------------------------------- ecs

private fun testEcs() {
    group("ECS: entities, components, hierarchy")

    val world = com.pix2d.engine.ecs.World("ECS")
    val e = world.createEntity("Player")
    check("entity registered", world.entities.contains(e))
    check("entity has transform", e.hasComponent<Transform>())
    e.transform.position = Vec2(2f, 3f)
    checkNear("transform stores position", e.getComponent<Transform>()!!.position.x, 2f)

    val sprite = e.addComponent(SpriteRenderer())
    check("component attached", e.getComponent<SpriteRenderer>() === sprite)
    check("component knows owner", sprite.entity === e)
    check("component count", e.getAllComponents().size == 2, "${e.getAllComponents().size}")

    check("remove component", e.removeComponent<SpriteRenderer>())
    check("component gone", e.getComponent<SpriteRenderer>() == null)
    check("removing twice returns false", !e.removeComponent<SpriteRenderer>())

    val parent = world.createEntity("Parent")
    parent.transform.position = Vec2(10f, 0f)
    e.transform.position = Vec2(1f, 1f)
    parent.addChild(e)
    check("child linked", e.parent === parent)
    checkNear("world position includes parent", e.getWorldPosition().x, 11f)

    val inactive = world.createEntity("Inactive")
    inactive.isActive = false
    check("inactive hierarchy detected", !inactive.isActiveInHierarchy())
    check("active hierarchy detected", e.isActiveInHierarchy())

    val copy = world.instantiate(e)
    check("instantiate creates new entity", copy !== e)
    check("instantiate copies name", copy.name == e.name)
    checkNear("instantiate copies position", copy.transform.position.x, 1f)

    world.destroyEntity(inactive)
    world.flushDestruction()
    check("destroy removes entity", !world.entities.contains(inactive))
}

// --------------------------------------------------------------- physics

private fun testPhysics() {
    group("Physics: gravity, collisions, triggers, raycasts")

    // Gravity integration
    val world = com.pix2d.engine.ecs.World("Physics")
    val body = world.createEntity("Ball")
    body.transform.position = Vec2(0f, 10f)
    val rb = body.addComponent(RigidBody2D())
    rb.velocity = Vec2.ZERO
    val physics = PhysicsWorld(world)
    physics.gravity = Vec2(0f, -10f)
    val y0 = body.transform.position.y
    repeat(10) { physics.step(1f / 60f) }
    check("gravity pulls body down", body.transform.position.y < y0, "${body.transform.position.y} vs $y0")
    check("falling body gains downward velocity", rb.velocity.y < 0f, "vy=${rb.velocity.y}")

    // Resting on a static floor: no tunnelling
    val world2 = com.pix2d.engine.ecs.World("Floor")
    val floor = world2.createEntity("Floor")
    floor.transform.position = Vec2(0f, 0f)
    val floorCollider = floor.addComponent(BoxCollider2D())
    floorCollider.size = Vec2(20f, 1f)
    val crate = world2.createEntity("Crate")
    crate.transform.position = Vec2(0f, 3f)
    val crateBody = crate.addComponent(RigidBody2D())
    crateBody.velocity = Vec2.ZERO
    val crateCollider = crate.addComponent(BoxCollider2D())
    crateCollider.size = Vec2(1f, 1f)
    val physics2 = PhysicsWorld(world2)
    physics2.gravity = Vec2(0f, -10f)
    repeat(180) { physics2.step(1f / 60f) }
    check("crate settles above floor", crate.transform.position.y > -0.5f, "y=${crate.transform.position.y}")
    check("crate does not fall through floor", crate.transform.position.y < 3f, "y=${crate.transform.position.y}")

    // Trigger detection
    val world3 = com.pix2d.engine.ecs.World("Trigger")
    val sensor = world3.createEntity("Sensor")
    sensor.transform.position = Vec2(0f, 0f)
    val sensorCollider = sensor.addComponent(BoxCollider2D())
    sensorCollider.size = Vec2(2f, 2f)
    sensorCollider.isTrigger = true
    val walker = world3.createEntity("Walker")
    walker.transform.position = Vec2(0.5f, 0f)
    val walkerCollider = walker.addComponent(BoxCollider2D())
    walkerCollider.size = Vec2(1f, 1f)
    val physics3 = PhysicsWorld(world3)
    physics3.gravity = Vec2.ZERO
    var enterCount = 0
    physics3.onTriggerEnter { enterCount++ }
    physics3.step(1f / 60f)
    check("trigger enter fires", enterCount >= 1, "fires=$enterCount")

    // Raycast
    val world4 = com.pix2d.engine.ecs.World("Ray")
    val wall = world4.createEntity("Wall")
    wall.transform.position = Vec2(5f, 0f)
    val wallCollider = wall.addComponent(BoxCollider2D())
    wallCollider.size = Vec2(1f, 10f)
    val physics4 = PhysicsWorld(world4)
    val hit = physics4.raycast(Vec2(0f, 0f), Vec2(1f, 0f), 20f)
    check("raycast hits wall", hit != null, "no hit")
    if (hit != null) {
        checkNear("raycast distance to wall", hit.distance, 4.5f, 0.6f)
        check("raycast reports entity", hit.entity === wall)
    }
    val miss = physics4.raycast(Vec2(0f, 0f), Vec2(0f, 1f), 20f)
    check("raycast misses when clear", miss == null)

    // Overlap query
    val world5 = com.pix2d.engine.ecs.World("Overlap")
    val target = world5.createEntity("Target")
    target.transform.position = Vec2(1f, 0f)
    val tc = target.addComponent(CircleCollider2D())
    tc.radius = 1f
    val physics5 = PhysicsWorld(world5)
    val overlaps = physics5.overlapCircle(Vec2(1.2f, 0f), 0.5f)
    check("overlap circle finds body", overlaps.isNotEmpty(), "n=${overlaps.size}")
    val outside = physics5.overlapCircle(Vec2(50f, 50f), 0.5f)
    check("overlap circle misses far body", outside.isEmpty())
}

// --------------------------------------------------- scene serialization

private fun testSceneSerialization() {
    group("Scenes: JSON round trip")

    val scene = Scene("RoundTrip")
    scene.backgroundColor = Color(0.1f, 0.2f, 0.3f, 1f)
    scene.gravity = Vec2(0f, -20f)
    val cam = scene.createCamera("Main Camera", Vec2(0f, 0f))
    scene.cameraEntityId = cam.id
    val player = scene.createEntity("Player")
    player.tag = "Player"
    player.transform.position = Vec2(3.5f, -2.25f)
    player.transform.rotation = 45f
    player.transform.scale = Vec2(2f, 2f)
    val renderer = player.addComponent(SpriteRenderer())
    renderer.sprite = com.pix2d.engine.components.Sprite().apply {
        texturePath = "Sprites/hero.png"
        color = Color(1f, 0.5f, 0.5f, 1f)
    }
    val collider = player.addComponent(BoxCollider2D())
    collider.size = Vec2(1.5f, 2.5f)
    collider.isTrigger = true
    val rigid = player.addComponent(RigidBody2D())
    rigid.mass = 4f
    rigid.bodyType = RigidBody2D.BodyType.KINEMATIC

    val json = scene.toJson()
    val restored = Scene.fromJson(json)

    check("scene name survives", restored.name == "RoundTrip")
    checkNear("gravity survives", restored.gravity.y, -20f)
    checkNear("background survives", restored.backgroundColor.b, 0.3f)
    check("camera id survives", restored.cameraEntityId > 0)
    check("entity count survives", restored.world.entities.size == scene.world.entities.size,
        "${restored.world.entities.size} vs ${scene.world.entities.size}")

    val rp = restored.world.entities.firstOrNull { it.name == "Player" }
    check("player entity restored", rp != null)
    if (rp != null) {
        check("player tag restored", rp.tag == "Player")
        checkNear("player x restored", rp.transform.position.x, 3.5f)
        checkNear("player rotation restored", rp.transform.rotation, 45f)
        checkNear("player scale restored", rp.transform.scale.x, 2f)
        val rr = rp.getComponent<SpriteRenderer>()
        check("sprite renderer restored", rr != null)
        check("sprite texture path restored", rr?.sprite?.texturePath == "Sprites/hero.png")
        val rc = rp.getComponent<BoxCollider2D>()
        check("collider restored", rc != null)
        checkNear("collider width restored", rc?.size?.x ?: 0f, 1.5f)
        check("trigger flag restored", rc?.isTrigger == true)
        val rb = rp.getComponent<RigidBody2D>()
        checkNear("rigidbody mass restored", rb?.mass ?: 0f, 4f)
        check("body type restored", rb?.bodyType == RigidBody2D.BodyType.KINEMATIC)
    }

    // Double round trip must be stable (no drift / duplicated components)
    val again = Scene.fromJson(restored.toJson())
    check("second round trip keeps entity count", again.world.entities.size == restored.world.entities.size)
    val againPlayer = again.world.entities.firstOrNull { it.name == "Player" }
    check("second round trip keeps one sprite", againPlayer?.getAllComponents()?.count { it is SpriteRenderer } == 1)

    // Hierarchy parents survive
    val parent = scene.createEntity("Group")
    val child = scene.createEntity("Child")
    parent.addChild(child)
    val hierarchy = Scene.fromJson(scene.toJson())
    val restoredChild = hierarchy.world.entities.firstOrNull { it.name == "Child" }
    check("child parent restored", restoredChild?.parent?.name == "Group", "parent=${restoredChild?.parent?.name}")

    // Malformed input must not throw
    val empty = Scene.fromJson(org.json.JSONObject())
    check("empty json yields empty scene", empty.world.entities.isEmpty())
    val junk = Scene.fromJson(org.json.JSONObject().put("entities", "not-an-array"))
    check("bad entities field is tolerated", junk.world.entities.isEmpty())
}

// -------------------------------------------------------------- prefabs

private fun testPrefabs() {
    group("Prefabs: subtree serialization + instantiation")

    val scene = Scene("PrefabHost")
    val root = scene.createEntity("Enemy")
    root.transform.position = Vec2(4f, 1f)
    root.tag = "Enemy"
    root.addComponent(BoxCollider2D()).apply { size = Vec2(2f, 2f) }
    val health = root.addComponent(com.pix2d.engine.scripting.DamageSource())
    health.damage = 25f
    val weapon = scene.createEntity("Weapon")
    weapon.transform.position = Vec2(0.5f, 0f)
    weapon.addComponent(SpriteRenderer()).apply { sprite = com.pix2d.engine.components.Sprite().apply { texturePath = "Sprites/sword.png" } }
    root.addChild(weapon)

    val doc = Scene.prefabToJson(root)
    check("prefab doc has kind", doc.optString("kind") == "prefab")
    val entities = doc.optJSONArray("entities")
    check("prefab includes child", entities != null && entities.length() == 2, "len=${entities?.length()}")

    val target = Scene("Target")
    val instance = Scene.entityFromJson(doc, target)
    check("prefab instantiates a root", instance != null)
    if (instance != null) {
        check("prefab root name", instance.name == "Enemy")
        checkNear("prefab root position", instance.transform.position.x, 4f)
        check("prefab children rebuilt", instance.children.size == 1, "children=${instance.children.size}")
        val child = instance.children.firstOrNull()
        check("prefab child name", child?.name == "Weapon")
        check("prefab child sprite path", child?.getComponent<SpriteRenderer>()?.sprite?.texturePath == "Sprites/sword.png")
        val ds = instance.getComponent<com.pix2d.engine.scripting.DamageSource>()
        checkNear("prefab data field survives", ds?.damage ?: 0f, 25f)
    }
    check("instantiation lands in target scene", target.world.entities.size == 2, "${target.world.entities.size}")
}

// ------------------------------------------------------------ animation

private fun testAnimation() {
    group("Animation: clips, frame sampling, tweens")

    val frames = (0 until 4).map { AnimationFrame(uvRect = Rect(it / 4f, 0f, 0.25f, 1f), duration = 0.25f) }
    val clip = AnimationClip("Walk", frames, loop = true, framerate = 4f)
    checkNear("clip duration", clip.duration, 1f)
    check("frame at t=0 is first", clip.getFrameIndex(0f) == 0)
    check("frame at t=0.3 is second", clip.getFrameIndex(0.3f) == 1, "idx=${clip.getFrameIndex(0.3f)}")
    check("frame at t=0.9 is fourth", clip.getFrameIndex(0.9f) == 3)
    check("loop wraps", clip.getFrameIndex(1.1f) == 0, "idx=${clip.getFrameIndex(1.1f)}")
    check("single frame clip is stable", AnimationClip("Idle", listOf(frames[0])).getFrameIndex(99f) == 0)

    val nonLoop = AnimationClip("OneShot", frames, loop = false)
    check("non-loop clamps at end", nonLoop.getFrameIndex(50f) == 3)

    val tweenValues = mutableListOf<Float>()
    val tween = Tween(duration = 1f, onUpdate = { tweenValues.add(it) })
    var completed = false
    tween.onComplete = { completed = true }
    repeat(70) { tween.update(1f / 60f) }
    check("tween reports completion", completed)
    check("tween emits eased values", tweenValues.isNotEmpty(), "n=${tweenValues.size}")
    check("tween ends at 1", tweenValues.lastOrNull()?.let { kotlin.math.abs(it - 1f) < 0.01f } == true,
        "last=${tweenValues.lastOrNull()}")

    val animatorOwner = com.pix2d.engine.ecs.World("Anim").createEntity("Sprite")
    animatorOwner.addComponent(SpriteRenderer())
    val animator = animatorOwner.addComponent(com.pix2d.engine.components.Animator())
    animator.addClip(clip)
    check("animator registers clip", animator.clips.containsKey("Walk"))
    check("animator plays clip by name", animator.play("Walk"))
    check("animator advances time", run {
        repeat(30) { animator.update(1f / 60f) }
        animator.time > 0f
    })
    animator.stop()
    check("animator stops", !animator.isPlaying)
}

// ------------------------------------------------------------ scripting

private fun testScripting() {
    group("Scripting: lifecycle, health, enemy AI, timers")

    val world = com.pix2d.engine.ecs.World("Scripts")
    Engine.world = world
    Engine.audio = com.pix2d.engine.audio.AudioEngine()
    Time.reset()

    val hero = world.createEntity("Hero")
    hero.tag = "Player"
    hero.transform.position = Vec2(0f, 0f)
    val health = HealthScript()
    health.maxHealth = 100f
    health.destroyOnDeath = false
    health.invulnerabilityTime = 0f
    health.entity = hero
    hero.addComponent(Holder()).script = health
    health.onStart()
    check("health starts full", health.currentHealth == 100f)
    Time.advance(0.1f)
    health.takeDamage(30f)
    checkNear("damage applied", health.currentHealth, 70f)
    Time.advance(0.1f)
    health.heal(10f)
    checkNear("heal applied", health.currentHealth, 80f)
    checkNear("health percent", health.healthPercent, 0.8f)
    Time.advance(0.1f)
    health.takeDamage(500f)
    checkNear("lethal damage clamps at zero", health.currentHealth, 0f)
    check("isDead reports death", health.isDead)

    // Invulnerability window blocks repeated hits
    val tank = world.createEntity("Tank")
    val tankHealth = HealthScript()
    tankHealth.maxHealth = 100f
    tankHealth.invulnerabilityTime = 1f
    tankHealth.destroyOnDeath = false
    tankHealth.entity = tank
    tank.addComponent(Holder()).script = tankHealth
    tankHealth.onStart()
    Time.advance(0.1f)
    tankHealth.takeDamage(10f)
    val afterFirst = tankHealth.currentHealth
    tankHealth.takeDamage(10f)
    checkNear("invulnerability blocks second hit", tankHealth.currentHealth, afterFirst)
    Time.advance(2f)
    tankHealth.takeDamage(10f)
    check("damage works after invulnerability", tankHealth.currentHealth < afterFirst, "${tankHealth.currentHealth}")

    // Timer-driven gameplay logic
    val timerScript = TimedScript()
    val timerOwner = world.createEntity("Timer")
    val bound = timerOwner.addComponent(Holder())
    bound.script = timerScript
    timerScript.entity = timerOwner
    timerScript.setTimer(0.5f) { timerScript.timerFired++ }
    repeat(60) { bound.update(1f / 60f) }
    check("script holder runs onStart once", timerScript.startCount == 1, "count=${timerScript.startCount}")
    check("script timer fires", timerScript.timerFired >= 1, "fires=${timerScript.timerFired}")

    check("script can find entity by tag", timerScript.countByTag("Player") == 1)
    check("script can query world", timerScript.worldEntityCount() == world.entities.size)

    // Animation clip assignment through script helper
    val animEntity = world.createEntity("Animated")
    animEntity.addComponent(SpriteRenderer())
    val scriptHolder = animEntity.addComponent(Holder())
    val animScript = AnimationScript()
    animScript.entity = animEntity
    scriptHolder.script = animScript
    val clip = AnimationClip.single(com.pix2d.engine.renderer.Texture(8, 8).also { it.name = "s.png" })
    animEntity.getComponent<com.pix2d.engine.components.Animator>()?.let { it.addClip(clip) }
        ?: animEntity.addComponent(com.pix2d.engine.components.Animator()).apply { addClip(clip) }
    animScript.playAnimation("Default")
    check("script plays animation clip", animEntity.getComponent<com.pix2d.engine.components.Animator>()?.isPlaying == true)

    Engine.world = null
    Engine.audio = null
}

private class TimedScript : com.pix2d.engine.scripting.GameScript() {
    var startCount = 0
    var timerFired = 0
    override fun onStart() { startCount++ }
    fun countByTag(tag: String): Int = findEntitiesWithTag(tag).size
    fun worldEntityCount(): Int = com.pix2d.engine.core.Engine.world?.entities?.size ?: 0
}

private class AnimationScript : com.pix2d.engine.scripting.GameScript()


// ----------------------------------------------------- playable templates

/**
 * Builds each starter template with the headless texture provider and simulates
 * it: the player must fall onto solid ground, coins must be collectable, enemies
 * must exist with behaviour attached, and the scene must survive a save/load
 * round trip unchanged. This is what "the template is playable" means in tests.
 */
private fun testTemplates() {
    group("Templates: platformer + top down are playable")

    for (kind in listOf(com.pix2d.engine.assets.Templates.Kind.EMPTY_2D, com.pix2d.engine.assets.Templates.Kind.PLATFORMER, com.pix2d.engine.assets.Templates.Kind.TOP_DOWN)) {
        val scene = com.pix2d.engine.assets.Templates.build(kind)
        check("${kind.label}: builds entities", scene.world.entities.size > 1, "${scene.world.entities.size}")
        check("${kind.label}: has a main camera", scene.getMainCamera() != null)

        val json = scene.toJson()
        val restored = Scene.fromJson(json)
        check("${kind.label}: survives JSON round trip",
            restored.world.entities.size == scene.world.entities.size,
            "${restored.world.entities.size} vs ${scene.world.entities.size}")
    }

    // ---- platformer simulation: gravity must be stopped by the ground.
    val platformer = com.pix2d.engine.assets.Templates.build(com.pix2d.engine.assets.Templates.Kind.PLATFORMER)
    Engine.world = platformer.world
    val player = platformer.world.findByTag("Player").firstOrNull()
    check("platformer: player exists", player != null)
    check("platformer: player is a sprite", player?.hasComponent<SpriteRenderer>() == true)
    check("platformer: player is animated", player?.hasComponent<com.pix2d.engine.components.Animator>() == true)
    check("platformer: player has a controller script", player?.hasComponent<com.pix2d.engine.scripting.ScriptHolder>() == true)
    check("platformer: terrain tilemap populated", run {
        val map = platformer.world.entities.firstOrNull { it.hasComponent<com.pix2d.engine.components.Tilemap>() }
            ?.getComponent<com.pix2d.engine.components.Tilemap>()
        (map?.tiles?.size ?: 0) > 20
    })
    check("platformer: coins present", platformer.world.findByTag("Pickup").size >= 5,
        "${platformer.world.findByTag("Pickup").size}")
    check("platformer: enemies present", platformer.world.findByTag("Enemy").isNotEmpty())
    check("platformer: camera follows player", run {
        val cam = platformer.getMainCamera()
        val holder = cam?.getComponent<com.pix2d.engine.scripting.ScriptHolder>()?.script
        holder is com.pix2d.engine.scripting.CameraFollowScript
    })

    val physics = PhysicsWorld(platformer.world)
    physics.gravity = platformer.gravity
    Engine.physics = physics
    if (player != null) {

        val start = player.transform.position.copyVec()
        repeat(240) { physics.step(1f / 60f) }
        val landed = player.transform.position.copyVec()
        check("platformer: player falls from spawn", landed.y < start.y, "start=${start.y} end=${landed.y}")
        check("platformer: player lands on ground (no fall through)", landed.y > -5f, "y=${landed.y}")
        check("platformer: player stays in the level", kotlin.math.abs(landed.x) < 20f, "x=${landed.x}")
    }

    // ---- coin collection: CoinScript destroys itself on trigger
    val coin = platformer.world.findByTag("Pickup").firstOrNull()
    if (coin != null) {
        val holder = coin.getComponent<com.pix2d.engine.scripting.ScriptHolder>()
        check("platformer: coin has script", holder != null)
        holder?.script?.entity = coin
        holder?.script?.onStart()
        val other = platformer.world.createEntity("Tester")
        other.tag = "Player"
        holder?.script?.onTriggerEnter2D(other)
        platformer.world.flushDestruction()
        check("platformer: coin is collected on trigger", !platformer.world.entities.contains(coin))
    }

    // ---- top down: no gravity, player must hold still when idle
    val topDown = com.pix2d.engine.assets.Templates.build(com.pix2d.engine.assets.Templates.Kind.TOP_DOWN)
    check("top down: uses lighting", topDown.useLighting)
    check("top down: has lights", topDown.world.entities.count { it.hasComponent<com.pix2d.engine.components.Light2D>() } >= 3)
    check("top down: has walls", topDown.world.findByTag("Wall").isNotEmpty())
    Engine.world = topDown.world
    val tdPlayer = topDown.world.findByTag("Player").firstOrNull()
    if (tdPlayer != null) {
        val before = tdPlayer.transform.position.copyVec()
        val tdPhysics = PhysicsWorld(topDown.world)
        tdPhysics.gravity = topDown.gravity
        repeat(120) { tdPhysics.step(1f / 60f) }
        check("top down: idle player does not drift",
            tdPlayer.transform.position.distance(before) < 0.5f,
            "moved ${tdPlayer.transform.position.distance(before)}")
    }

    // ---- every script a template attaches must exist in the registry
    for (kind in listOf(com.pix2d.engine.assets.Templates.Kind.PLATFORMER, com.pix2d.engine.assets.Templates.Kind.TOP_DOWN)) {
        val names = com.pix2d.engine.assets.Templates.availableScripts()
        val used: List<String> = com.pix2d.engine.assets.Templates.scriptsUsedBy(kind)
        val missing: List<String> = used.filter { scriptName -> names.indexOf(scriptName) < 0 }
        check("$kind: template scripts are registered", missing.isEmpty(), "missing=$missing")
    }
    val scene = com.pix2d.engine.assets.Templates.build(com.pix2d.engine.assets.Templates.Kind.PLATFORMER)
    for (entity in scene.world.entities) {
        val script = entity.getComponent<com.pix2d.engine.scripting.ScriptHolder>()?.script
        val scriptName: String? = if (script == null) null else script.javaClass.simpleName
        check("script $scriptName is registry-known",
            script == null || scriptName in com.pix2d.engine.assets.Templates.availableScripts(),
            scriptName ?: "none")
    }

    Engine.world = null
    Engine.physics = null
}

// -------------------------------------------------- mutation safety

/**
 * Components and systems legitimately spawn/destroy entities mid-frame
 * (spawners, bullets, pickups). These reproduce the crashes that pattern used
 * to cause: ConcurrentModificationException and double destruction.
 */
private fun testMutationSafety() {
    group("Loop safety: spawning and destroying mid-frame")

    val world = com.pix2d.engine.ecs.World("Mutation")

    val spawner = world.createEntity("Spawner")
    val spawnerRb = spawner.addComponent(RigidBody2D())
    spawnerRb.bodyType = RigidBody2D.BodyType.KINEMATIC
    spawner.addComponent(SpawnerComponent(world, 3))

    var crashed: String? = null
    try {
        repeat(10) { world.update(1f / 60f) }
    } catch (e: Throwable) {
        crashed = e.toString()
    }
    check("spawning mid-update does not crash", crashed == null, crashed ?: "")
    // World.update snapshots the entity list, so a spawner contributes one
    // entity per frame instead of tripping over its own insertions.
    check("spawner produced children", world.entities.count { it.name.startsWith("Bullet") } == 3,
        "bullets=${world.entities.count { it.name.startsWith("Bullet") }}")

    // Destroy during update, including a parent whose children must also go.
    val doomedWorld = com.pix2d.engine.ecs.World("Doom")
    repeat(5) { i ->
        val e = doomedWorld.createEntity("Doomed$i")
        e.addComponent(SelfDestructComponent())
    }
    crashed = null
    try {
        repeat(3) { doomedWorld.update(1f / 60f) }
    } catch (e: Throwable) {
        crashed = e.toString()
    }
    check("destroying mid-update does not crash", crashed == null, crashed ?: "")
    check("every self-destructing entity removed", doomedWorld.entities.isEmpty(), "left=${doomedWorld.entities.size}")

    // Parent destroyed with children queued alongside it must not double-destroy.
    val treeWorld = com.pix2d.engine.ecs.World("Tree")
    val parent = treeWorld.createEntity("Parent")
    val childA = treeWorld.createEntity("ChildA")
    val childB = treeWorld.createEntity("ChildB")
    parent.addChild(childA)
    parent.addChild(childB)
    crashed = null
    try {
        treeWorld.destroyEntity(parent)
        treeWorld.destroyEntity(childA)
        treeWorld.destroyEntity(childB)
        treeWorld.flushDestruction()
    } catch (e: Throwable) {
        crashed = e.toString()
    }
    check("destroying parent and children together is safe", crashed == null, crashed ?: "")
    check("whole tree removed", treeWorld.entities.isEmpty(), "left=${treeWorld.entities.size}")

    // A timer callback that schedules another timer must not corrupt the queue.
    Engine.world = world
    com.pix2d.engine.core.TimerQueue.clear()
    var chainRuns = 0
    fun chain() {
        chainRuns++
        if (chainRuns < 5) com.pix2d.engine.core.Engine.scheduleTimer(0.01f) { chain() }
    }
    com.pix2d.engine.core.Engine.scheduleTimer(0.01f) { chain() }
    crashed = null
    try {
        repeat(20) { com.pix2d.engine.core.TimerQueue.tick(1f / 60f) }
    } catch (e: Throwable) {
        crashed = e.toString()
    }
    check("timer callbacks may schedule timers", crashed == null, crashed ?: "")
    check("timer chain completed", chainRuns == 5, "runs=$chainRuns")
    check("timer queue drained", com.pix2d.engine.core.TimerQueue.count() == 0, "left=${com.pix2d.engine.core.TimerQueue.count()}")
    Engine.world = null
}

private class SpawnerComponent(
    private val world: com.pix2d.engine.ecs.World,
    private val maxSpawns: Int
) : com.pix2d.engine.ecs.Component() {
    private var spawned = 0
    override fun update(dt: Float) {
        if (spawned >= maxSpawns) return
        spawned++
        val bullet = world.createEntity("Bullet$spawned")
        bullet.transform.position = Vec2(spawned.toFloat(), 0f)
        bullet.addComponent(BoxCollider2D()).size = Vec2(0.2f, 0.2f)
    }
}

private class SelfDestructComponent : com.pix2d.engine.ecs.Component() {
    private var age = 0f
    override fun update(dt: Float) {
        age += dt
        if (age > 0.02f) entity?.let { owner ->
            // Route through the owning world so destruction stays deferred.
            owner.destroy()
        }
    }
}

// ------------------------------------------------- templates + hierarchy

private fun testScenesAndTemplates() {
    group("Scenes: factory helpers, duplicates, unique names")

    val scene = Scene("Factory")
    val sprite = scene.createSprite("Coin", Vec2(1f, 2f), Vec2(1f, 1f))
    check("createSprite makes entity", scene.world.entities.contains(sprite))
    check("createSprite attaches renderer", sprite.hasComponent<SpriteRenderer>())

    val camera = scene.createCamera("Cam")
    check("camera has camera component", camera.hasComponent<com.pix2d.engine.components.CameraComponent>())
    check("main camera resolvable", scene.getMainCamera() != null)

    val body = scene.createPhysicsBody("Crate", Vec2(0f, 0f), Vec2(1f, 1f))
    check("physics body has rigidbody", body.hasComponent<RigidBody2D>())
    check("physics body has collider", body.hasComponent<BoxCollider2D>())

    val text = scene.createText("Label", "Hello", Vec2.ZERO)
    check("world text created", text.hasComponent<com.pix2d.engine.components.WorldText>())

    val dup = scene.duplicateEntity(sprite)
    check("duplicate gets unique name", dup.name != sprite.name, "${dup.name} vs ${sprite.name}")
    check("duplicate offsets position", dup.transform.position.x != sprite.transform.position.x)
    check("uniqueName avoids collision", scene.uniqueName("Coin") != "Coin")

    val found = scene.findEntity(sprite.name)
    check("find by name works", found === sprite)
    check("find by tag works", scene.findEntitiesByTag("Untagged").isNotEmpty())

    val destroyed = scene.world.entities.size
    scene.destroyEntity(dup)
    scene.world.flushDestruction()
    check("destroy reduces entity count", scene.world.entities.size < destroyed)

    // Platformer/top-down starter content
    val starter = Scene("Starter")
    starter.createStarterLevel()
    check("starter level creates entities", starter.world.entities.size > 3, "${starter.world.entities.size}")
    check("starter level has camera", starter.getMainCamera() != null)
    check("starter level round trips", Scene.fromJson(starter.toJson()).world.entities.size == starter.world.entities.size)
}

// ------------------------------------------------------- frame resilience

/** A script that throws, to prove one bad behaviour cannot kill the frame. */
private class ThrowingScript : com.pix2d.engine.scripting.GameScript() {
    var calls = 0
    override fun onUpdate(deltaTime: Float) {
        calls++
        throw IllegalStateException("script blew up")
    }
}

/**
 * Runs one frame the way the GL thread does: the scene is simulated inside the
 * engine's failure boundary, so a throwing script is caught by real code rather
 * than by a try/catch written for the test.
 */
private fun simulateFrame(
    boundary: com.pix2d.engine.utils.FrameBoundary,
    scene: Scene
): Boolean {
    var completed = false
    val ok = boundary.run("Update") {
        scene.world.update(0f)
        for (entity in scene.world.entities.toList()) {
            for (component in entity.getAllComponents()) {
                if (component is Holder && component.enabled) {
                    if (!component.hasStarted) { component.script.onStart(); component.hasStarted = true }
                    component.script.onUpdate(0f)
                }
            }
        }
        completed = true
    }
    // A frame that threw must not have reached its last step.
    require(ok == completed) { "frame boundary reported $ok but completed=$completed" }
    return ok
}

private fun sceneWithThrowingScript(name: String): Scene {
    val scene = Scene("Resilience")
    scene.createCamera("Cam")
    val bad = scene.world.createEntity(name)
    val holder = bad.addComponent<Holder>()
    holder.script = ThrowingScript()
    holder.hasStarted = false
    return scene
}

private fun testFrameResilience() {
    group("Frame resilience: a failing frame is reported, never fatal")

    // 1. A throwing script is caught; the loop keeps running and every failed
    //    frame is counted.
    val scene = sceneWithThrowingScript("Bad")
    var reported = 0
    val logged = mutableListOf<String>()
    val boundary = com.pix2d.engine.utils.FrameBoundary { message, _ -> logged.add(message) }
    boundary.onFailure = { reported++ }

    var crashed: Throwable? = null
    try {
        repeat(5) { simulateFrame(boundary, scene) }
    } catch (t: Throwable) {
        crashed = t
    }
    check("frame boundary never rethrows a script failure", crashed == null, crashed?.toString() ?: "")
    check("every failed frame is counted", boundary.totalFailures == 5, "failures=${boundary.totalFailures}")
    check("failure message names the cause", boundary.lastFailure?.contains("script blew up") == true,
        boundary.lastFailure ?: "null")
    check("failure message names the step", boundary.lastFailure?.contains("Update") == true,
        boundary.lastFailure ?: "null")
    check("full stack traces are capped", logged.size == com.pix2d.engine.utils.FrameBoundary.MAX_FULL_LOGS,
        "logged=${logged.size}")
    check("host is notified about the first failures", reported == com.pix2d.engine.utils.FrameBoundary.MAX_FULL_LOGS,
        "reported=$reported")
    check("loop is not declared broken yet", !boundary.isBroken)

    // 2. A healthy frame clears the streak, but the history is kept.
    val holder = scene.world.entities.first { it.name == "Bad" }.getComponent<Holder>()
    holder!!.script = com.pix2d.engine.scripting.PlaceholderScript()
    check("a healthy frame succeeds again", simulateFrame(boundary, scene))
    check("success resets the consecutive counter", boundary.consecutiveFailures == 0)
    // A success does not erase the failures that came before it.
    check("total failures survive for diagnostics", boundary.totalFailures == 5, "total=${boundary.totalFailures}")

    // 3. A permanently broken scene is detected, and logging stays bounded even
    //    after 200 bad frames (~3 extra log lines, not 200).
    val brokenScene = sceneWithThrowingScript("Bad2")
    val brokenLogged = mutableListOf<String>()
    val broken = com.pix2d.engine.utils.FrameBoundary { message, _ -> brokenLogged.add(message) }
    repeat(200) { simulateFrame(broken, brokenScene) }
    check("broken loop is detected", broken.isBroken)
    val logCap = com.pix2d.engine.utils.FrameBoundary.MAX_FULL_LOGS + 1
    check("broken loop backs off logging", brokenLogged.size <= logCap, "logged=${brokenLogged.size}")
    check("broken loop keeps counting without throwing", broken.totalFailures == 200)
    check("backoff flag is set", broken.isBackingOff)

    // 4. reset() returns the boundary to a clean state (used when a scene reloads).
    broken.reset()
    check("reset clears counters", broken.totalFailures == 0 && broken.consecutiveFailures == 0)
    check("reset clears the last failure", broken.lastFailure == null && !broken.isBroken && !broken.isBackingOff)
}

// ------------------------------------------------------ project on disk

/**
 * The "New Project" path, end to end, on a real directory: what the Maker writes
 * is what the player and the Maker read back. This is the path that has to work
 * for the launcher, so it is tested with the same code the device runs (the
 * project store is deliberately free of Android APIs).
 */
private fun testProjectFolders() {
    group("Projects: create, validate, repair, duplicate on disk")

    val temp = kotlin.io.path.createTempDirectory("pix2d-bench").toFile()
    try {
        // 1. A platformer project is complete and openable.
        val root = File(temp, "MyGame")
        val created = com.pix2d.engine.project.ProjectStore.create(
            root, "MyGame", com.pix2d.engine.assets.Templates.Kind.PLATFORMER
        )
        check("project creation reports success", created.ok, created.warning ?: "")
        check("project has no degradation warning", created.warning == null, created.warning ?: "")
        check("project wrote a start scene", created.scenePath == "Scenes/Level 1.scene", "${created.scenePath}")
        check("project scene has entities", created.entityCount > 5, "${created.entityCount}")

        for (folder in com.pix2d.engine.project.ProjectStore.FOLDERS) {
            check("project has $folder folder", File(root, folder).isDirectory)
        }
        val settingsFile = File(root, "ProjectSettings.json")
        check("project settings written", settingsFile.isFile)
        val settings = com.pix2d.engine.project.ProjectSettings()
        check("project settings parse", settings.load(settingsFile))
        check("settings name the project", settings.projectName == "MyGame", settings.projectName)
        check("settings point at the written scene",
            settings.startScene == "Scenes/Level 1.scene", settings.startScene)
        check("settings have a usable package id",
            settings.packageId.matches(Regex("com\\.pix2d\\.[a-z0-9]+")), settings.packageId)

        // 2. Reading it back gives a playable scene (camera + a player).
        val loaded = com.pix2d.engine.project.ProjectStore.validate(root, settings.startScene)
        check("written scene validates", loaded.ok, loaded.warning ?: "")
        check("validated scene has a camera", loaded.warning == null, loaded.warning ?: "")
        val scene = Scene.fromJson(JSONObject.fromString(File(root, settings.startScene).readText()))
        check("scene has a main camera", scene.getMainCamera() != null)
        check("platformer scene has a player", scene.world.findByTag("Player").isNotEmpty())

        // 3. A missing start scene is detected instead of silently opening blank.
        val missing = com.pix2d.engine.project.ProjectStore.validate(root, "Scenes/Nope.scene")
        check("missing scene is reported", !missing.ok && missing.warning?.contains("Missing") == true,
            missing.warning ?: "")

        // 4. A corrupt scene file is reported, not thrown.
        File(root, "Scenes/Bad.scene").writeText("{ this is not json")
        val corrupt = com.pix2d.engine.project.ProjectStore.validate(root, "Scenes/Bad.scene")
        check("corrupt scene is reported", !corrupt.ok, corrupt.warning ?: "")

        // 5. A template that cannot build still yields an openable project.
        val partialRoot = File(temp, "Partial")
        val partial = com.pix2d.engine.project.ProjectStore.create(
            partialRoot, "Partial", com.pix2d.engine.assets.Templates.Kind.PLATFORMER,
            installAssets = { false } // pretend every starter asset is missing
        )
        check("creation survives missing starter assets", partial.ok, partial.warning ?: "")
        check("missing assets are reported", partial.warning?.contains("Starter assets missing") == true,
            partial.warning ?: "")
        check("scene is still written", partial.scenePath != null && partial.entityCount > 0)

        // 6. Half-written folders (interrupted creation) are cleaned up.
        val junk = File(temp, "Broken_1").apply { mkdirs(); File(this, "Sprites").mkdirs() }
        File(temp, "Empty_1").mkdirs()
        File(temp, "Good").apply { mkdirs() }.let { File(it, "ProjectSettings.json").writeText("{}") }
        val removed = com.pix2d.engine.project.ProjectStore.cleanupBroken(temp)
        check("incomplete folders removed", removed.containsAll(listOf("Broken_1", "Empty_1")),
            "removed=$removed")
        check("real projects are kept", File(temp, "MyGame").isDirectory && File(temp, "Good").isDirectory)
        check("junk folder is gone", !junk.exists())

        // 7. Duplication copies content instead of creating an empty project.
        val copyRoot = File(temp, "MyGame_copy")
        check("duplicate succeeds", com.pix2d.engine.project.ProjectStore.duplicate(root, copyRoot))
        check("duplicate has the scene",
            File(copyRoot, "Scenes/Level 1.scene").isFile)
        check("duplicate is openable",
            com.pix2d.engine.project.ProjectStore.validate(copyRoot, "Scenes/Level 1.scene").ok)

        // 8. Creation into an unwritable location fails cleanly (no crash, no half project).
        val blocked = File(temp, "blocked")
        blocked.writeText("not a directory")
        val refused = com.pix2d.engine.project.ProjectStore.create(
            File(blocked, "Child"), "Nope", com.pix2d.engine.assets.Templates.Kind.EMPTY_2D
        )
        check("unwritable target fails cleanly", !refused.ok, refused.warning ?: "")
        check("failure explains itself", !refused.warning.isNullOrBlank())
    } finally {
        temp.deleteRecursively()
    }
}

// ---------------------------------------------------- authoring visibility

/**
 * Objects the Maker creates must be visible without extra setup. A renderer with a
 * null sprite draws nothing, which used to make "Add > Sprite" look like the editor
 * had done nothing — one of the ways the app appeared broken.
 */
private fun testAuthoringVisibility() {
    group("Authoring: new objects are visible, placeholder sprites resolve")

    val scene = Scene("Authoring")
    val sprite = scene.createSprite("Sprite", Vec2.ZERO, Vec2(1f, 1f))
    val renderer = sprite.getComponent<SpriteRenderer>()
    check("createSprite attaches a renderer", renderer != null)
    check("new sprite has a placeholder sprite", renderer?.sprite != null, "sprite=${renderer?.sprite}")
    check("placeholder points at the engine texture",
        renderer?.sprite?.texturePath == Scene.DEFAULT_SPRITE_PATH, "${renderer?.sprite?.texturePath}")
    check("placeholder has a real size", renderer?.getEffectiveSize()?.x ?: 0f > 0f,
        "${renderer?.getEffectiveSize()}")

    // Size drives the drawn quad: an explicit size wins over texture-derived size.
    val placeholder = Scene("Sizing").defaultSprite()
    check("placeholder size is one unit", placeholder.widthInUnits == 1f, "${placeholder.widthInUnits}")
    check("placeholder height is one unit", placeholder.heightInUnits == 1f, "${placeholder.heightInUnits}")

    val sized = com.pix2d.engine.components.Sprite().apply { size = Vec2(3f, 2f) }
    check("explicit size wins for width", sized.widthInUnits == 3f, "${sized.widthInUnits}")
    check("explicit size wins for height", sized.heightInUnits == 2f, "${sized.heightInUnits}")

    // Every object type the hierarchy can create has something to draw.
    val camera = scene.createCamera("Camera")
    check("camera has a camera component", camera.getComponent<com.pix2d.engine.components.CameraComponent>() != null)
    val body = scene.createPhysicsBody("Crate", Vec2(1f, 1f), Vec2(1f, 1f))
    check("physics body has a visible collider",
        body.getComponent<BoxCollider2D>() != null || body.getComponent<SpriteRenderer>() != null)
    val text = scene.createText("Label", "Hi", Vec2.ZERO)
    check("text object has content", text.getComponent<com.pix2d.engine.components.WorldText>()?.text == "Hi")

    // A placeholder survives the JSON round trip the project format uses.
    val restored = Scene.fromJson(scene.toJson())
    val restoredSprite = restored.world.entities.firstOrNull { it.name == "Sprite" }
    check("placeholder survives save/load",
        restoredSprite?.getComponent<SpriteRenderer>()?.sprite?.texturePath == Scene.DEFAULT_SPRITE_PATH,
        "${restoredSprite?.getComponent<SpriteRenderer>()?.sprite?.texturePath}")
}

// ------------------------------------------------- JSON API compatibility

/**
 * The engine compiles against the Maven org.json artifact (compileOnly) but runs
 * against Android's implementation. The two differ: Android has no
 * put(String, float), so a Float passed straight to put() compiles and then dies
 * with NoSuchMethodError on device — which is what silently stopped scenes from
 * being saved. These checks pin the rule: floats go through JsonUtils.
 */
private fun testJsonCompatibility() {
    group("JSON: floats use the portable writer")

    val json = org.json.JSONObject()
    com.pix2d.engine.utils.JsonUtils.jsonPut(json, "speed", 1.5f)
    check("float written through JsonUtils round trips",
        json.optDouble("speed", -1.0) == 1.5, "${json.optDouble("speed", -1.0)}")

    val scene = Scene("Json")
    scene.createEntity("Thing").addComponent<com.pix2d.engine.components.Transform>().rotation = 33.5f
    val encoded = scene.toJson().toString(2)
    check("rotation survives scene serialization", encoded.contains("33.5"), encoded.take(120))

    // A Float handed to put() must fail loudly in the bench, mirroring the device.
    var failed = false
    try {
        org.json.JSONObject().put("bad", 0.5f)
    } catch (t: Throwable) {
        failed = true
    }
    check("a raw Float argument to put() is rejected", failed)

    // A scene survives JSON twice without losing entities or drifting values.
    val once = Scene.fromJson(JSONObject(scene.toJson().toString(2)))
    val twice = Scene.fromJson(JSONObject(once.toJson().toString(2)))
    check("two round trips keep every entity",
        twice.world.entities.size == scene.world.entities.size,
        "${twice.world.entities.size} vs ${scene.world.entities.size}")
    check("two round trips keep rotations",
        twice.world.entities.filter { it.hasComponent<com.pix2d.engine.components.Transform>() }
            .map { it.getComponent<com.pix2d.engine.components.Transform>()!!.rotation }
            .contains(33.5f))
}
