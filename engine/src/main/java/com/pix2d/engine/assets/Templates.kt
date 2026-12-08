package com.pix2d.engine.assets

import com.pix2d.engine.animation.AnimationClip
import com.pix2d.engine.components.Animator
import com.pix2d.engine.components.AudioSource
import com.pix2d.engine.components.BoxCollider2D
import com.pix2d.engine.components.CameraComponent
import com.pix2d.engine.components.CircleCollider2D
import com.pix2d.engine.components.Light2D
import com.pix2d.engine.components.ParticleSystem
import com.pix2d.engine.components.RigidBody2D
import com.pix2d.engine.components.Sprite
import com.pix2d.engine.components.SpriteRenderer
import com.pix2d.engine.components.Tilemap
import com.pix2d.engine.components.WorldText
import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.Vec2
import com.pix2d.engine.renderer.Texture
import com.pix2d.engine.scene.Scene
import com.pix2d.engine.scripting.CameraFollowScript
import com.pix2d.engine.scripting.CoinScript
import com.pix2d.engine.scripting.EnemyAIScript
import com.pix2d.engine.scripting.HealthScript
import com.pix2d.engine.scripting.PatrolScript
import com.pix2d.engine.scripting.PlatformerControllerScript
import com.pix2d.engine.scripting.ScriptHolder
import com.pix2d.engine.scripting.ScriptRegistry
import com.pix2d.engine.scripting.TopDownControllerScript

/**
 * Starter games that are genuinely playable the moment a project is created.
 *
 * These build a complete scene graph (camera, player, terrain, hazards, pickups,
 * UI, audio) out of the bundled [AssetLibrary] art. They run both on device —
 * where textures resolve through the asset manager — and in the headless bench,
 * where a synthetic texture is substituted, so the output can be tested.
 */
object Templates {

    enum class Kind(val label: String, val description: String) {
        EMPTY_2D("Empty 2D", "Camera and lighting, ready for your own art"),
        PLATFORMER("Platformer", "Run, jump, collect coins, stomp slimes"),
        TOP_DOWN("Top Down", "8-way movement over a tiled world with enemies")
    }

    /** Texture source used while building a scene (device: real, bench: synthetic). */
    interface Textures {
        fun get(path: String): Texture?
        fun size(path: String): Vec2
    }

    /**
     * Texture provider used when no GL context exists (headless bench, or scene
     * generation off the render thread). Sizes mirror the AssetLibrary metadata
     * so generated scenes are identical to the on-device result.
     */
    object NullTextures : Textures {
        private val sizes: Map<String, Vec2> = mapOf(
            "Sprites/hero.png" to Vec2(64f, 16f),
            "Sprites/slime.png" to Vec2(32f, 16f),
            "Sprites/coin.png" to Vec2(32f, 8f),
            "Sprites/bullet.png" to Vec2(8f, 8f),
            "Sprites/spark.png" to Vec2(8f, 8f),
            "Sprites/heart.png" to Vec2(11f, 10f),
            "Sprites/tileset.png" to Vec2(128f, 32f),
            "Sprites/background.png" to Vec2(64f, 64f),
            "Sprites/white.png" to Vec2(4f, 4f)
        )
        private val cache = HashMap<String, Texture>()

        override fun get(path: String): Texture? {
            val size = sizes[path] ?: Vec2(16f, 16f)
            return cache.getOrPut(path) {
                Texture(size.x.toInt(), size.y.toInt()).also { t -> t.name = path }
            }
        }

        override fun size(path: String): Vec2 = sizes[path] ?: Vec2(16f, 16f)
    }

    /** File name a template's main scene is saved under inside Scenes/. */
    fun sceneFileName(kind: Kind): String = when (kind) {
        Kind.EMPTY_2D -> "Main.scene"
        Kind.PLATFORMER -> "Level 1.scene"
        Kind.TOP_DOWN -> "World.scene"
    }

    fun build(kind: Kind, textures: Textures = NullTextures): Scene = when (kind) {
        Kind.EMPTY_2D -> emptyScene(textures)
        Kind.PLATFORMER -> platformer(textures)
        Kind.TOP_DOWN -> topDown(textures)
    }

    // ------------------------------------------------------------- helpers

    private fun spriteEntity(
        scene: Scene,
        name: String,
        path: String,
        position: Vec2,
        size: Vec2,
        textures: Textures
    ): Entity {
        val entity = scene.createEntity(name, position)
        val renderer = entity.addComponent<SpriteRenderer>()
        renderer.size = size
        renderer.sprite = Sprite(textures.get(path)).apply {
            texturePath = path
            pixelsPerUnit = 16f
        }
        return entity
    }

    private fun tiledSpriteEntity(
        scene: Scene,
        name: String,
        path: String,
        position: Vec2,
        size: Vec2,
        textures: Textures
    ): Entity {
        val entity = spriteEntity(scene, name, path, position, size, textures)
        entity.getComponent<SpriteRenderer>()?.sprite?.tiled = true
        return entity
    }

    private fun addAnimation(entity: Entity, path: String, frameWidth: Int, frameHeight: Int,
                             frames: Int, framerate: Float, textures: Textures): Animator {
        val texture = textures.get(path)
        val animator = entity.addComponent<Animator>()
        if (texture != null && texture.width > 1) {
            val columns = (texture.width / frameWidth).coerceAtLeast(1)
            val rows = (texture.height / frameHeight).coerceAtLeast(1)
            val clip = AnimationClip.fromSpriteSheet(
                "Idle", texture, columns, rows, framerate, 0,
                frameCount = frames.coerceAtMost(columns * rows), loop = true
            )
            animator.addClip(clip)
            animator.play(clip)
        }
        return animator
    }

    private fun scriptHolder(entity: Entity, script: com.pix2d.engine.scripting.GameScript): ScriptHolder {
        val holder = entity.addComponent<ScriptHolder>()
        holder.script = script
        script.entity = entity
        return holder
    }

    private fun camera(scene: Scene, position: Vec2, size: Float, background: Color): Entity {
        val cam = scene.createEntity("Main Camera", position)
        val component = cam.addComponent<CameraComponent>()
        component.isMain = true
        component.orthographicSize = size
        component.backgroundColor = background
        scene.cameraEntityId = cam.id
        return cam
    }

    private fun music(volume: Float = 0.35f): AudioSource {
        val source = AudioSource()
        source.clipName = "Audio/music_loop.wav"
        source.volume = volume
        source.loop = true
        source.playOnAwake = false // the engine starts music explicitly, not as SFX
        return source
    }

    // ------------------------------------------------------------- scenes

    private fun emptyScene(textures: Textures): Scene {
        val scene = Scene("Main")
        scene.backgroundColor = Color(0.075f, 0.086f, 0.12f, 1f)
        camera(scene, Vec2(0f, 1f), 6f, scene.backgroundColor)
        val light = scene.createEntity("Sun", Vec2(0f, 6f))
        light.addComponent<Light2D>().apply {
            lightType = Light2D.LightType.DIRECTIONAL
            intensity = 0.9f
            radius = 20f
            color = Color(1f, 0.96f, 0.88f, 1f)
        }
        scene.useLighting = false
        scene.isDirty = false
        return scene
    }

    private fun platformer(textures: Textures): Scene {
        val scene = Scene("Level 1")
        scene.backgroundColor = Color(0.09f, 0.12f, 0.2f, 1f)
        scene.gravity = Vec2(0f, -22f)

        // Parallax-ish backdrop (a single stretched sprite keeps the frame cheap)
        tiledSpriteEntity(scene, "Backdrop", "Sprites/background.png", Vec2(0f, 1f), Vec2(40f, 14f), textures)
            .getComponent<SpriteRenderer>()?.sprite?.let {
                it.sortingLayer = -10
                it.color = Color(0.55f, 0.6f, 0.85f, 1f)
            }

        val cam = camera(scene, Vec2(0f, 1.5f), 5.5f, scene.backgroundColor)
        cam.addComponent<Light2D>().apply {
            lightType = Light2D.LightType.POINT
            intensity = 1.15f
            radius = 12f
            color = Color(1f, 0.94f, 0.82f, 1f)
        }

        // ---- terrain as a real tilemap (16px tiles, 8 per row)
        val tiles = scene.createEntity("Terrain", Vec2(0f, 0f))
        tiles.tag = "Platform"
        val tilemap = tiles.addComponent<Tilemap>()
        tilemap.tileSize = Vec2(1f, 1f)
        tilemap.tilesetName = "Sprites/tileset.png"
        tilemap.tilesPerRow = 8
        tilemap.tileCount = 16
        val groundRow = -3
        for (x in -14..14) tilemap.setTile(x, groundRow - 1, 2)   // dirt
        for (x in -14..14) tilemap.setTile(x, groundRow, 1)       // grass top
        tilemap.fill(8, groundRow + 2, 9, groundRow + 2, 4)       // brick ledge
        for (x in -2..2) tilemap.setTile(x, groundRow + 6, 15)    // lava ceiling? no: clear
        tilemap.fill(-2, groundRow + 6, 2, groundRow + 6, 0)
        // colliders for the tile rows instead of per-tile bodies
        tiles.addComponent<BoxCollider2D>().apply { size = Vec2(29f, 2f); offset = Vec2(0f, groundRow.toFloat()) }

        fun platform(x: Float, y: Float, w: Float): Entity {
            val p = scene.createEntity("Platform", Vec2(x, y))
            p.tag = "Platform"
            p.addComponent<BoxCollider2D>().apply { size = Vec2(w, 0.5f) }
            val r = p.addComponent<SpriteRenderer>()
            r.size = Vec2(w, 0.5f)
            r.sprite = Sprite(textures.get("Sprites/tileset.png")).apply {
                texturePath = "Sprites/tileset.png"
                uvRect = com.pix2d.engine.math.Rect(6f / 8f, 0.5f, 1f / 8f, 0.5f)
                tiled = true
                pixelsPerUnit = 16f
            }
            return p
        }
        platform(4f, -0.6f, 3f)
        platform(-1f, 0.8f, 3f)
        platform(7f, 1.6f, 3f)

        // ---- player
        // Ground surface sits at y = -2.0; spawn so the feet rest just above it.
        val player = spriteEntity(scene, "Player", "Sprites/hero.png",
            Vec2(-8f, -1.4f), Vec2(1f, 1f), textures)
        player.tag = "Player"
        player.addComponent<RigidBody2D>().apply {
            gravityScale = 1f
            freezeRotation = true
            friction = 0.15f
            useGravity = true
        }
        player.addComponent<BoxCollider2D>().apply { size = Vec2(0.7f, 0.95f) }
        addAnimation(player, "Sprites/hero.png", 16, 16, 4, 10f, textures)
        scriptHolder(player, PlatformerControllerScript())
        player.addComponent<AudioSource>().apply {
            clipName = "Audio/land.wav"
            volume = 0.5f
            playOnAwake = false
        }

        // ---- collectibles
        val coinPositions = listOf(
            Vec2(-7f, -1.2f), Vec2(-6f, -1.2f), Vec2(3.5f, 0.1f), Vec2(4.5f, 0.1f),
            Vec2(7f, 2.2f), Vec2(-1f, 1.4f), Vec2(10f, -1.2f)
        )
        for ((index, position) in coinPositions.withIndex()) {
            val coin = spriteEntity(scene, "Coin $index", "Sprites/coin.png", position, Vec2(0.7f, 0.7f), textures)
            coin.tag = "Pickup"
            coin.addComponent<CircleCollider2D>().apply { radius = 0.28f; isTrigger = true }
            addAnimation(coin, "Sprites/coin.png", 8, 8, 4, 8f, textures)
            scriptHolder(coin, CoinScript())
        }

        // ---- enemies
        for ((index, x) in listOf(-2f, 7f).withIndex()) {
            val slime = spriteEntity(scene, "Slime ${index + 1}", "Sprites/slime.png",
                Vec2(x, -2.4f), Vec2(1f, 1f), textures)
            slime.tag = "Enemy"
            slime.addComponent<RigidBody2D>().apply { freezeRotation = true; gravityScale = 1f }
            slime.addComponent<BoxCollider2D>().apply { size = Vec2(0.9f, 0.7f) }
            addAnimation(slime, "Sprites/slime.png", 16, 16, 2, 3f, textures)
            scriptHolder(slime, if (index == 0) PatrolScript() else EnemyAIScript())
            scriptHolder(slime, HealthScript().also {
                it.maxHealth = 30f
                it.invulnerabilityTime = 0.2f
            })
        }

        // ---- hazard + goal
        val spikes = scene.createEntity("Spikes", Vec2(11f, -1.75f))
        spikes.tag = "Hazard"
        val spikeMap = spikes.addComponent<Tilemap>()
        spikeMap.tileSize = Vec2(1f, 1f)
        spikeMap.tilesetName = "Sprites/tileset.png"
        spikeMap.tilesPerRow = 8
        spikeMap.tileCount = 16
        for (x in 0..1) spikeMap.setTile(x, 0, 11)
        spikes.addComponent<BoxCollider2D>().apply { size = Vec2(2f, 0.5f); isTrigger = true }

        val goal = scene.createEntity("Goal", Vec2(12.5f, -1f))
        goal.tag = "Goal"
        goal.addComponent<BoxCollider2D>().apply { size = Vec2(1f, 2f); isTrigger = true }
        goal.addComponent<ParticleSystem>().apply {
            startColor = Color(0.4f, 1f, 0.7f, 1f)
            endColor = Color(0.2f, 0.6f, 1f, 0f)
            emissionRate = 24f
            lifetime = 1.2f
            startSpeed = 1.2f
            startSize = 0.18f
        }

        // ---- UI text + music
        val hud = scene.createEntity("HUD", Vec2(0f, 4.2f))
        hud.addComponent<WorldText>().apply {
            text = "Left / Right to run, Jump to hop"
            fontSize = 20f
            color = Color(1f, 1f, 1f, 0.75f)
        }
        val audio = scene.createEntity("Audio", Vec2.ZERO)
        audio.addComponent(music())

        // ---- camera follows the player once the game runs
        scriptHolder(cam, CameraFollowScript().also { it.targetTag = "Player" })

        scene.addTag("Goal")
        scene.addTag("Hazard")
        scene.isDirty = false
        return scene
    }

    private fun topDown(textures: Textures): Scene {
        val scene = Scene("World")
        scene.backgroundColor = Color(0.06f, 0.08f, 0.11f, 1f)
        scene.gravity = Vec2.ZERO
        scene.useLighting = true
        scene.ambientLight = Color(0.3f, 0.32f, 0.42f, 1f)

        camera(scene, Vec2(0f, 0f), 8f, scene.backgroundColor)

        // floor
        val floor = scene.createEntity("Floor", Vec2.ZERO)
        val map = floor.addComponent<Tilemap>()
        map.tileSize = Vec2(1f, 1f)
        map.tilesetName = "Sprites/tileset.png"
        map.tilesPerRow = 8
        map.tileCount = 16
        for (y in -9..9) for (x in -14..14) {
            val checker = (x + y) % 2 == 0
            map.setTile(x, y, if (checker) 3 else 2)
        }

        // walls around the arena
        fun wall(x: Float, y: Float, w: Float, h: Float) {
            val entity = scene.createEntity("Wall", Vec2(x, y))
            entity.tag = "Wall"
            entity.addComponent<BoxCollider2D>().apply { size = Vec2(w, h) }
            entity.addComponent<SpriteRenderer>().apply {
                size = Vec2(w, h)
                sprite = Sprite(textures.get("Sprites/tileset.png")).apply {
                    texturePath = "Sprites/tileset.png"
                    uvRect = com.pix2d.engine.math.Rect(3f / 8f, 0f, 1f / 8f, 0.5f)
                    tiled = true
                    pixelsPerUnit = 16f
                }
            }
        }
        wall(0f, 9.5f, 30f, 1f)
        wall(0f, -9.5f, 30f, 1f)
        wall(-14.5f, 0f, 1f, 20f)
        wall(14.5f, 0f, 1f, 20f)

        // player with a torch light
        val player = spriteEntity(scene, "Player", "Sprites/hero.png", Vec2(0f, 0f), Vec2(1f, 1f), textures)
        player.tag = "Player"
        player.addComponent<RigidBody2D>().apply { useGravity = false; freezeRotation = true }
        player.addComponent<CircleCollider2D>().apply { radius = 0.42f }
        addAnimation(player, "Sprites/hero.png", 16, 16, 4, 8f, textures)
        scriptHolder(player, TopDownControllerScript())
        player.addComponent<Light2D>().apply {
            lightType = Light2D.LightType.POINT
            intensity = 1f
            radius = 5.5f
            color = Color(1f, 0.9f, 0.7f, 1f)
        }

        // enemies that chase, each carrying a light so the arena is readable
        for ((index, position) in listOf(Vec2(6f, 5f), Vec2(-7f, -4f), Vec2(9f, -6f)).withIndex()) {
            val enemy = spriteEntity(scene, "Slime ${index + 1}", "Sprites/slime.png",
                position, Vec2(1f, 1f), textures)
            enemy.tag = "Enemy"
            enemy.addComponent<RigidBody2D>().apply { useGravity = false; freezeRotation = true }
            enemy.addComponent<CircleCollider2D>().apply { radius = 0.45f }
            addAnimation(enemy, "Sprites/slime.png", 16, 16, 2, 3f, textures)
            scriptHolder(enemy, EnemyAIScript())
            enemy.addComponent<Light2D>().apply {
                intensity = 0.7f
                radius = 3.2f
                color = Color(0.5f, 1f, 0.6f, 1f)
            }
        }

        // coins
        for ((index, position) in listOf(Vec2(-5f, 5f), Vec2(3f, -3f), Vec2(0f, 7f), Vec2(10f, 2f)).withIndex()) {
            val coin = spriteEntity(scene, "Coin $index", "Sprites/coin.png", position, Vec2(0.7f, 0.7f), textures)
            coin.tag = "Pickup"
            coin.addComponent<CircleCollider2D>().apply { radius = 0.3f; isTrigger = true }
            addAnimation(coin, "Sprites/coin.png", 8, 8, 4, 8f, textures)
            scriptHolder(coin, CoinScript())
        }

        val hud = scene.createEntity("HUD", Vec2(0f, 8.2f))
        hud.addComponent<WorldText>().apply {
            text = "Drag to move, collect the coins"
            fontSize = 18f
            color = Color(1f, 1f, 1f, 0.7f)
        }
        scene.createEntity("Audio", Vec2.ZERO).addComponent(music(0.3f))

        scene.isDirty = false
        return scene
    }

    /** Script names available to templates (used to validate the JSON written to disk). */
    fun availableScripts(): List<String> = ScriptRegistry.builtIn.getNames()

    /** Asset library paths a template needs copied into the project. */
    fun assetsUsedBy(kind: Kind): List<String> = when (kind) {
        Kind.EMPTY_2D -> listOf("Sprites/white.png")
        Kind.PLATFORMER -> listOf(
            "Sprites/hero.png", "Sprites/slime.png", "Sprites/coin.png",
            "Sprites/tileset.png", "Sprites/background.png", "Sprites/spark.png",
            "Audio/music_loop.wav", "Audio/land.wav", "Audio/coin.wav", "Audio/jump.wav"
        )
        Kind.TOP_DOWN -> listOf(
            "Sprites/hero.png", "Sprites/slime.png", "Sprites/coin.png",
            "Sprites/tileset.png", "Audio/music_loop.wav", "Audio/coin.wav"
        )
    }

    /** Names of scripts a built-in template relies on. */
    fun scriptsUsedBy(kind: Kind): List<String> = when (kind) {
        Kind.EMPTY_2D -> emptyList()
        Kind.PLATFORMER -> listOf(
            PlatformerControllerScript::class.java.simpleName,
            CoinScript::class.java.simpleName,
            PatrolScript::class.java.simpleName,
            EnemyAIScript::class.java.simpleName,
            HealthScript::class.java.simpleName,
            CameraFollowScript::class.java.simpleName
        )
        Kind.TOP_DOWN -> listOf(
            TopDownControllerScript::class.java.simpleName,
            CoinScript::class.java.simpleName,
            EnemyAIScript::class.java.simpleName
        )
    }
}

/** Convenience used by templates and tests. */
private fun Scene.addTag(tag: String) {
    if (!tags.contains(tag)) tags.add(tag)
}
