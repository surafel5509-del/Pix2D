package com.pix2d.engine.scene

import com.pix2d.engine.components.Animator
import com.pix2d.engine.components.AudioSource
import com.pix2d.engine.components.BoxCollider2D
import com.pix2d.engine.components.CameraComponent
import com.pix2d.engine.components.Canvas
import com.pix2d.engine.components.CircleCollider2D
import com.pix2d.engine.components.Light2D
import com.pix2d.engine.components.ParticleSystem
import com.pix2d.engine.components.PolygonCollider2D
import com.pix2d.engine.components.PrefabInstance
import com.pix2d.engine.components.RectTransform
import com.pix2d.engine.components.RigidBody2D
import com.pix2d.engine.components.ScriptComponent
import com.pix2d.engine.components.ShapeRenderer
import com.pix2d.engine.components.Sprite
import com.pix2d.engine.components.SpriteRenderer
import com.pix2d.engine.components.Tilemap
import com.pix2d.engine.components.Transform
import com.pix2d.engine.scripting.DamageSource
import com.pix2d.engine.scripting.ScriptHolder
import com.pix2d.engine.components.TriggerArea
import com.pix2d.engine.components.WorldText
import com.pix2d.engine.ecs.Component
import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.ecs.World
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.MathUtils
import com.pix2d.engine.utils.JsonUtils
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2
import org.json.JSONArray
import org.json.JSONObject

/**
 * A scene = a world + lighting + editor metadata. Saved as JSON so project
 * files stay diff-able and human editable.
 */
class Scene(var name: String = "Untitled Scene") {
    val world: World = World(name)
    var backgroundColor: Color = Color(0.08f, 0.09f, 0.13f, 1f)
    var ambientLight: Color = Color(0.45f, 0.45f, 0.55f, 1f)
    var useLighting: Boolean = false
    var cameraEntityId: Int = -1
    var isDirty: Boolean = false
    var filePath: String = ""
    var gravity: Vec2 = Vec2(0f, -9.81f)
    var tags: MutableList<String> = mutableListOf("Untagged", "Player", "Enemy", "Pickup", "Platform", "Trigger", "MainCamera", "UI")
    var layers: MutableList<String> = mutableListOf("Default", "TransparentFX", "Ignore Raycast", "Water", "UI", "Player", "Enemy", "Ground")

    init { world.gravity = gravity }

    // ------------------------------------------------------------ creation

    fun createEntity(entityName: String = "GameObject"): Entity {
        val entity = world.createEntity(entityName)
        if (!entity.hasComponent<Transform>()) entity.addComponent<Transform>()
        isDirty = true
        return entity
    }

    fun createEntity(entityName: String, position: Vec2): Entity =
        createEntity(entityName).also { it.transform.position = position.copyVec() }

    /**
     * A sprite that is visible without any setup.
     *
     * A renderer with a null sprite draws nothing, so "Add > Sprite" used to add an
     * object you could only see through the selection outline. It now gets the
     * engine's built-in sprite, which is replaced the moment a texture is assigned
     * (and which renders as a plain quad if no art is loaded at all).
     */
    fun createSprite(name: String, position: Vec2 = Vec2.ZERO, size: Vec2 = Vec2.ONE): Entity {
        val entity = createEntity(name, position)
        val renderer = entity.addComponent<SpriteRenderer>()
        renderer.size = size
        renderer.sprite = defaultSprite()
        return entity
    }

    /**
     * Built-in placeholder sprite. The texture is resolved lazily by the host
     * (see [Engine.render]) because GL objects only exist on the render thread.
     */
    fun defaultSprite(): Sprite = Sprite(
        texturePath = DEFAULT_SPRITE_PATH,
        size = Vec2(1f, 1f)
    ).also { it.pixelsPerUnit = 16f }

    fun createCamera(name: String = "Main Camera", position: Vec2 = Vec2.ZERO): Entity {
        val entity = createEntity(name, position)
        val camera = entity.addComponent<CameraComponent>()
        camera.isMain = true
        cameraEntityId = entity.id
        return entity
    }

    fun createPhysicsBody(name: String, position: Vec2 = Vec2.ZERO, size: Vec2 = Vec2.ONE): Entity {
        val entity = createEntity(name, position)
        entity.addComponent<RigidBody2D>()
        val collider = entity.addComponent<BoxCollider2D>()
        collider.size = size
        return entity
    }

    fun createParticleSystem(name: String, position: Vec2 = Vec2.ZERO): Entity {
        val entity = createEntity(name, position)
        entity.addComponent<ParticleSystem>()
        return entity
    }

    fun createTilemap(name: String, position: Vec2 = Vec2.ZERO): Entity {
        val entity = createEntity(name, position)
        entity.addComponent<Tilemap>()
        return entity
    }

    fun createLight(name: String, position: Vec2 = Vec2.ZERO): Entity {
        val entity = createEntity(name, position)
        entity.addComponent<Light2D>()
        useLighting = true
        return entity
    }

    fun createCanvas(name: String = "Canvas"): Entity {
        val entity = createEntity(name)
        entity.addComponent<Canvas>()
        entity.addComponent<RectTransform>()
        return entity
    }

    fun createSound(name: String, clipName: String = ""): Entity {
        val entity = createEntity(name)
        entity.addComponent<AudioSource>().clipName = clipName
        return entity
    }

    fun createText(name: String, text: String, position: Vec2 = Vec2.ZERO): Entity {
        val entity = createEntity(name, position)
        entity.addComponent<WorldText>().text = text
        return entity
    }

    fun createShape(name: String, shape: ShapeRenderer.Shape, position: Vec2 = Vec2.ZERO, size: Vec2 = Vec2.ONE, color: Color = Color.WHITE): Entity {
        val entity = createEntity(name, position)
        val renderer = entity.addComponent<ShapeRenderer>()
        renderer.shape = shape; renderer.size = size; renderer.color = color
        return entity
    }

    /** A ready-to-run playable character. */
    fun createPlayer(position: Vec2 = Vec2.ZERO): Entity {
        val entity = createSprite("Player", position, Vec2(1f, 1f))
        entity.tag = "Player"
        val body = entity.addComponent<RigidBody2D>()
        body.gravityScale = 3f
        body.freezeRotation = true
        val collider = entity.addComponent<BoxCollider2D>()
        collider.size = Vec2(0.8f, 0.95f)
        val shape = entity.addComponent<ShapeRenderer>()
        shape.shape = ShapeRenderer.Shape.RECT
        shape.size = Vec2(0.8f, 0.95f)
        shape.color = Color(0.35f, 0.75f, 1f, 1f)
        entity.addComponent<com.pix2d.engine.scripting.ScriptHolder>()
            .script = com.pix2d.engine.scripting.PlatformerControllerScript()
        return entity
    }

    /** A basic level: ground, a couple of platforms and a player. */
    fun createStarterLevel() {
        createCamera("Main Camera", Vec2(0f, 2f)).getComponent<CameraComponent>()?.let {
            it.orthographicSize = 6f
            it.backgroundColor = Color(0.07f, 0.09f, 0.14f, 1f)
        }
        val ground = createEntity("Ground", Vec2(0f, -3.5f))
        ground.tag = "Platform"
        ground.addComponent<BoxCollider2D>().size = Vec2(20f, 1f)
        val groundVisual = ground.addComponent<ShapeRenderer>()
        groundVisual.shape = ShapeRenderer.Shape.RECT
        groundVisual.size = Vec2(20f, 1f)
        groundVisual.color = Color(0.22f, 0.28f, 0.36f, 1f)

        val platform = createEntity("Platform", Vec2(3f, -1f))
        platform.tag = "Platform"
        platform.addComponent<BoxCollider2D>().size = Vec2(4f, 0.5f)
        val visual = platform.addComponent<ShapeRenderer>()
        visual.size = Vec2(4f, 0.5f)
        visual.color = Color(0.3f, 0.4f, 0.5f, 1f)

        createPlayer(Vec2(-4f, -1.5f))
        isDirty = true
    }

    // --------------------------------------------------------------- query

    fun findEntity(entityName: String): Entity? = world.find(entityName)
    fun findEntitiesByTag(tag: String): List<Entity> = world.findByTag(tag)
    fun getMainCamera(): Entity? {
        world.entities.firstOrNull { it.getComponent<CameraComponent>()?.isMain == true }?.let { return it }
        return world.entities.firstOrNull { it.hasComponent<CameraComponent>() }
    }
    fun getCameraComponent(): CameraComponent? = getMainCamera()?.getComponent()
    fun getSortedRenderables(): List<Entity> = world.entities
        .filter { it.isActiveInHierarchy() }
        .filter {
            (it.getComponent<SpriteRenderer>()?.enabled == true) ||
                (it.getComponent<ShapeRenderer>() != null) ||
                (it.getComponent<Tilemap>() != null) ||
                (it.getComponent<ParticleSystem>() != null) ||
                (it.getComponent<WorldText>() != null)
        }
        .sortedWith(compareBy(
            { it.layer },
            { it.getComponent<SpriteRenderer>()?.sortingLayer ?: it.getComponent<Tilemap>()?.sortingLayer ?: 0 },
            { it.getComponent<SpriteRenderer>()?.orderInLayer ?: 0 },
            { -it.transform.worldPosition.y }
        ))

    fun destroyEntity(entity: Entity) { world.destroyEntity(entity); isDirty = true }
    fun destroyImmediate(entity: Entity) { world.destroyImmediate(entity); isDirty = true }

    fun duplicateEntity(entity: Entity): Entity {
        val copy = world.instantiate(entity)
        copy.name = uniqueName(entity.name)
        copy.transform.position = copy.transform.position + Vec2(0.5f, 0.5f)
        isDirty = true
        return copy
    }

    fun uniqueName(base: String): String {
        if (world.find(base) == null) return base
        var index = 1
        var candidate = "$base ($index)"
        while (world.find(candidate) != null) { index++; candidate = "$base ($index)" }
        return candidate
    }

    fun clear() {
        world.clear()
        cameraEntityId = -1
        isDirty = true
    }

    // ------------------------------------------------------------ serialize

    fun toJson(): JSONObject {
        val root = JSONObject()
        root.put("format", FORMAT_VERSION)
        root.put("name", name)
        root.put("backgroundColor", colorToJson(backgroundColor))
        root.put("ambientLight", colorToJson(ambientLight))
        root.put("useLighting", useLighting)
        root.put("gravity", vec2ToJson(gravity))
        root.put("cameraEntityId", cameraEntityId)
        root.put("tags", JSONArray(tags))
        root.put("layers", JSONArray(layers))

        val entityArray = JSONArray()
        for (entity in world.entities) {
            entityArray.put(writeEntity(entity))
        }
        root.put("entities", entityArray)
        return root
    }

    fun writeEntity(entity: Entity): JSONObject {
        val json = JSONObject()
        json.put("id", entity.id)
        json.put("name", entity.name)
        json.put("tag", entity.tag)
        json.put("layer", entity.layer)
        json.put("isActive", entity.isActive)
        json.put("parentId", entity.parent?.id ?: -1)

        val components = JSONArray()
        for (component in entity.getAllComponents()) {
            if (component is Transform) {
                val t = JSONObject()
                t.put("type", "Transform")
                t.put("position", vec2ToJson(component.position))
                JsonUtils.jsonPut(t, "rotation", component.rotation)
                t.put("scale", vec2ToJson(component.scale))
                components.put(t)
            } else {
                writeComponent(component)?.let { components.put(it) }
            }
        }
        json.put("components", components)
        return json
    }

    internal fun writeComponent(component: Component): JSONObject? {
        val json = JSONObject()
        when (component) {
            is SpriteRenderer -> {
                json.put("type", "SpriteRenderer")
                json.put("enabled", component.enabled)
                json.put("size", vec2ToJson(component.size))
                json.put("material", component.material)
                json.put("drawMode", component.drawMode.name)
                val sprite = component.sprite
                if (sprite != null) {
                    val s = JSONObject()
                    // Explicit size is what makes the engine placeholder sprite draw at
                    // the authored size; without it a reload would fall back to the
                    // texture-derived size.
                    JsonUtils.jsonPut(s, "size", sprite.size.x)
                    JsonUtils.jsonPut(s, "sizeY", sprite.size.y)
                    s.put("texturePath", sprite.texturePath)
                    s.put("color", colorToJson(sprite.color))
                    s.put("flipX", sprite.flipX)
                    s.put("flipY", sprite.flipY)
                    s.put("pivot", vec2ToJson(sprite.pivot))
                    JsonUtils.jsonPut(s, "pixelsPerUnit", sprite.pixelsPerUnit)
                    s.put("uvRect", rectToJson(sprite.uvRect))
                    s.put("sortingLayer", sprite.sortingLayer)
                    s.put("orderInLayer", sprite.orderInLayer)
                    s.put("tiled", sprite.tiled)
                    json.put("sprite", s)
                }
            }
            is ShapeRenderer -> {
                json.put("type", "ShapeRenderer")
                json.put("enabled", component.enabled)
                json.put("shape", component.shape.name)
                json.put("size", vec2ToJson(component.size))
                json.put("color", colorToJson(component.color))
                json.put("outline", component.outline)
                JsonUtils.jsonPut(json, "outlineWidth", component.outlineWidth)
            }
            is CameraComponent -> {
                json.put("type", "CameraComponent")
                json.put("enabled", component.enabled)
                json.put("isMain", component.isMain)
                JsonUtils.jsonPut(json, "orthographicSize", component.orthographicSize)
                JsonUtils.jsonPut(json, "zoom", component.zoom)
                json.put("backgroundColor", colorToJson(component.backgroundColor))
                json.put("followTargetId", component.followTarget?.id ?: -1)
                JsonUtils.jsonPut(json, "followLerp", component.followLerp)
                json.put("useBounds", component.useBounds)
                component.bounds?.let { json.put("bounds", rectToJson(it)) }
            }
            is RigidBody2D -> {
                json.put("type", "RigidBody2D")
                json.put("enabled", component.enabled)
                json.put("bodyType", component.bodyType.name)
                JsonUtils.jsonPut(json, "mass", component.mass)
                JsonUtils.jsonPut(json, "gravityScale", component.gravityScale)
                JsonUtils.jsonPut(json, "linearDrag", component.linearDrag)
                JsonUtils.jsonPut(json, "angularDrag", component.angularDrag)
                json.put("useGravity", component.useGravity)
                json.put("freezeRotation", component.freezeRotation)
                JsonUtils.jsonPut(json, "bounciness", component.bounciness)
                JsonUtils.jsonPut(json, "friction", component.friction)
            }
            is BoxCollider2D -> {
                json.put("type", "BoxCollider2D")
                json.put("enabled", component.enabled)
                json.put("size", vec2ToJson(component.size))
                json.put("offset", vec2ToJson(component.offset))
                json.put("isTrigger", component.isTrigger)
            }
            is CircleCollider2D -> {
                json.put("type", "CircleCollider2D")
                json.put("enabled", component.enabled)
                JsonUtils.jsonPut(json, "radius", component.radius)
                json.put("offset", vec2ToJson(component.offset))
                json.put("isTrigger", component.isTrigger)
            }
            is PolygonCollider2D -> {
                json.put("type", "PolygonCollider2D")
                json.put("enabled", component.enabled)
                val points = JSONArray()
                component.points.forEach { points.put(vec2ToJson(it)) }
                json.put("points", points)
                json.put("isTrigger", component.isTrigger)
            }
            is ParticleSystem -> {
                json.put("type", "ParticleSystem")
                json.put("enabled", component.enabled)
                json.put("maxParticles", component.maxParticles)
                JsonUtils.jsonPut(json, "emissionRate", component.emissionRate)
                JsonUtils.jsonPut(json, "lifetime", component.lifetime)
                JsonUtils.jsonPut(json, "startSpeed", component.startSpeed)
                JsonUtils.jsonPut(json, "startSize", component.startSize)
                json.put("startColor", colorToJson(component.startColor))
                json.put("endColor", colorToJson(component.endColor))
                JsonUtils.jsonPut(json, "gravityModifier", component.gravityModifier)
                json.put("shape", component.shape.name)
                JsonUtils.jsonPut(json, "spreadDegrees", component.spreadDegrees)
                JsonUtils.jsonPut(json, "directionDegrees", component.directionDegrees)
            }
            is Tilemap -> {
                json.put("type", "Tilemap")
                json.put("enabled", component.enabled)
                json.put("tileSize", vec2ToJson(component.tileSize))
                json.put("tilesetName", component.tilesetName)
                json.put("tilesPerRow", component.tilesPerRow)
                json.put("tileCount", component.tileCount)
                json.put("sortingLayer", component.sortingLayer)
                val tiles = JSONArray()
                component.tiles.forEach { (key, id) -> tiles.put(JSONArray().put(key).put(id)) }
                json.put("tiles", tiles)
            }
            is Light2D -> {
                json.put("type", "Light2D")
                json.put("enabled", component.enabled)
                json.put("lightType", component.lightType.name)
                JsonUtils.jsonPut(json, "intensity", component.intensity)
                JsonUtils.jsonPut(json, "radius", component.radius)
                json.put("color", colorToJson(component.color))
                JsonUtils.jsonPut(json, "falloff", component.falloff)
                JsonUtils.jsonPut(json, "direction", component.direction)
                JsonUtils.jsonPut(json, "coneAngle", component.coneAngle)
            }
            is Animator -> {
                json.put("type", "Animator")
                json.put("enabled", component.enabled)
                json.put("controllerName", component.controllerName)
                JsonUtils.jsonPut(json, "speed", component.speed)
                json.put("loop", component.loop)
                json.put("clipNames", JSONArray(component.clips.keys.toList()))
            }
            is AudioSource -> {
                json.put("type", "AudioSource")
                json.put("enabled", component.enabled)
                json.put("clipName", component.clipName)
                JsonUtils.jsonPut(json, "volume", component.volume)
                JsonUtils.jsonPut(json, "pitch", component.pitch)
                json.put("loop", component.loop)
                json.put("playOnAwake", component.playOnAwake)
            }
            is WorldText -> {
                json.put("type", "WorldText")
                json.put("enabled", component.enabled)
                json.put("text", component.text)
                JsonUtils.jsonPut(json, "fontSize", component.fontSize)
                json.put("color", colorToJson(component.color))
                json.put("alignment", component.alignment.name)
            }
            is Canvas -> {
                json.put("type", "Canvas")
                json.put("enabled", component.enabled)
                json.put("renderMode", component.renderMode.name)
                json.put("sortingOrder", component.sortingOrder)
                json.put("referenceSize", vec2ToJson(component.referenceSize))
            }
            is RectTransform -> {
                json.put("type", "RectTransform")
                json.put("enabled", component.enabled)
                json.put("anchoredPosition", vec2ToJson(component.anchoredPosition))
                json.put("sizeDelta", vec2ToJson(component.sizeDelta))
                json.put("anchorMin", vec2ToJson(component.anchorMin))
                json.put("anchorMax", vec2ToJson(component.anchorMax))
                json.put("pivot", vec2ToJson(component.pivot))
            }
            is ScriptHolder -> {
                json.put("type", "Script")
                json.put("enabled", component.enabled)
                json.put("scriptName", component.script.javaClass.simpleName)
            }
            is ScriptComponent -> {
                json.put("type", "ScriptComponent")
                json.put("enabled", component.enabled)
                json.put("scriptName", component.scriptName)
                val variables = JSONObject()
                component.variables.forEach { (k, v) -> variables.put(k, v) }
                json.put("variables", variables)
            }
            is TriggerArea -> {
                json.put("type", "TriggerArea")
                json.put("enabled", component.enabled)
                json.put("size", vec2ToJson(component.size))
                json.put("targetTag", component.targetTag)
            }
            is DamageSource -> {
                json.put("type", "DamageSource")
                json.put("enabled", component.enabled)
                JsonUtils.jsonPut(json, "damage", component.damage)
            }
            is PrefabInstance -> {
                json.put("type", "PrefabInstance")
                json.put("enabled", component.enabled)
                json.put("prefabPath", component.prefabPath)
            }
            else -> {
                json.put("type", component.javaClass.simpleName)
                json.put("enabled", component.enabled)
            }
        }
        return json
    }

    companion object {
        const val FORMAT_VERSION = 2

        /** Engine-provided placeholder texture, created on demand by the asset manager. */
        const val DEFAULT_SPRITE_PATH = "__default_sprite"

        fun fromJson(json: JSONObject): Scene {
            val scene = Scene(json.optString("name", "Untitled Scene"))
            json.optJSONObject("backgroundColor")?.let { scene.backgroundColor = colorFromJson(it) }
            json.optJSONObject("ambientLight")?.let { scene.ambientLight = colorFromJson(it) }
            scene.useLighting = json.optBoolean("useLighting", false)
            json.optJSONArray("gravity")?.let { scene.gravity = vec2FromJson(it) }
            scene.cameraEntityId = json.optInt("cameraEntityId", -1)
            json.optJSONArray("tags")?.let { array ->
                scene.tags.clear()
                for (i in 0 until array.length()) scene.tags.add(array.getString(i))
            }
            json.optJSONArray("layers")?.let { array ->
                scene.layers.clear()
                for (i in 0 until array.length()) scene.layers.add(array.getString(i))
            }

            val entitiesJson = json.optJSONArray("entities") ?: return scene
            val idMap = HashMap<Int, Entity>()
            val parents = HashMap<Entity, Int>()
            for (i in 0 until entitiesJson.length()) {
                val entityJson = entitiesJson.getJSONObject(i)
                val entity = scene.world.createEntity(entityJson.optString("name", "GameObject"))
                entity.tag = entityJson.optString("tag", "Untagged")
                entity.layer = entityJson.optInt("layer", 0)
                entity.isActive = entityJson.optBoolean("isActive", true)
                if (!entity.hasComponent<Transform>()) entity.addComponent<Transform>()
                idMap[entityJson.optInt("id", -1)] = entity
                val parentId = entityJson.optInt("parentId", -1)
                if (parentId > 0) parents[entity] = parentId
                val components = entityJson.optJSONArray("components") ?: continue
                for (j in 0 until components.length()) {
                    readComponent(entity, components.getJSONObject(j))
                }
            }
            for ((entity, parentId) in parents) {
                idMap[parentId]?.addChild(entity)
            }
            scene.isDirty = false
            return scene
        }

        // ----------------------------------------------------- prefab support

        /** Serializes an entity and all of its descendants into a prefab document. */
        fun prefabToJson(entity: Entity): JSONObject {
            val root = JSONObject()
            root.put("format", FORMAT_VERSION)
            root.put("kind", "prefab")
            root.put("name", entity.name)
            val entities = JSONArray()
            fun writeTree(node: Entity) {
                entities.put(writeEntityStatic(node))
                node.children.forEach { writeTree(it) }
            }
            writeTree(entity)
            root.put("entities", entities)
            return root
        }

        private fun writeEntityStatic(entity: Entity): JSONObject {
            val json = JSONObject()
            json.put("id", entity.id)
            json.put("name", entity.name)
            json.put("tag", entity.tag)
            json.put("layer", entity.layer)
            json.put("isActive", entity.isActive)
            json.put("parentId", entity.parent?.id ?: -1)
            val components = JSONArray()
            val writer = Scene("__prefab")
            for (component in entity.getAllComponents()) {
                if (component is Transform) {
                    val t = JSONObject()
                    t.put("type", "Transform")
                    t.put("position", vec2ToJson(component.position))
                    JsonUtils.jsonPut(t, "rotation", component.rotation)
                    t.put("scale", vec2ToJson(component.scale))
                    components.put(t)
                } else {
                    writer.writeComponent(component)?.let { components.put(it) }
                }
            }
            json.put("components", components)
            return json
        }

        /** Rebuilds an entity tree from a prefab document into [scene]. */
        fun entityFromJson(json: JSONObject, scene: Scene): Entity? {
            val entitiesJson = json.optJSONArray("entities") ?: return null
            if (entitiesJson.length() == 0) return null
            val idMap = HashMap<Int, Entity>()
            val parents = HashMap<Entity, Int>()
            for (i in 0 until entitiesJson.length()) {
                val entityJson = entitiesJson.getJSONObject(i)
                val entity = scene.world.createEntity(entityJson.optString("name", "GameObject"))
                entity.tag = entityJson.optString("tag", "Untagged")
                entity.layer = entityJson.optInt("layer", 0)
                entity.isActive = entityJson.optBoolean("isActive", true)
                if (!entity.hasComponent<Transform>()) entity.addComponent<Transform>()
                idMap[entityJson.optInt("id", -1)] = entity
                val parentId = entityJson.optInt("parentId", -1)
                if (parentId > 0) parents[entity] = parentId
                entityJson.optJSONArray("components")?.let { components ->
                    for (j in 0 until components.length()) {
                        readComponent(entity, components.getJSONObject(j))
                    }
                }
            }
            for ((entity, parentId) in parents) {
                idMap[parentId]?.addChild(entity)
            }
            return idMap.values.firstOrNull { it.parent == null } ?: idMap.values.firstOrNull()
        }

        private fun readComponent(entity: Entity, json: JSONObject) {
            val enabled = json.optBoolean("enabled", true)
            when (json.optString("type")) {
                "Transform" -> {
                    val transform = entity.getComponent<Transform>() ?: entity.addComponent()
                    json.optJSONArray("position")?.let { transform.position = vec2FromJson(it) }
                    transform.rotation = json.optDouble("rotation", 0.0).toFloat()
                    json.optJSONArray("scale")?.let { transform.scale = vec2FromJson(it) }
                }
                "SpriteRenderer" -> {
                    val renderer = entity.addComponent<SpriteRenderer>()
                    renderer.enabled = enabled
                    json.optJSONArray("size")?.let { renderer.size = vec2FromJson(it) }
                    renderer.material = json.optString("material", "Default-Sprite")
                    val spriteJson = json.optJSONObject("sprite")
                    if (spriteJson != null) {
                        val sprite = com.pix2d.engine.components.Sprite()
                        sprite.texturePath = spriteJson.optString("texturePath", "")
                        spriteJson.optJSONObject("color")?.let { sprite.color = colorFromJson(it) }
                        sprite.flipX = spriteJson.optBoolean("flipX", false)
                        sprite.flipY = spriteJson.optBoolean("flipY", false)
                        spriteJson.optJSONArray("pivot")?.let { sprite.pivot = vec2FromJson(it) }
                        sprite.pixelsPerUnit = spriteJson.optDouble("pixelsPerUnit", 100.0).toFloat()
                        spriteJson.optJSONObject("uvRect")?.let { sprite.uvRect = rectFromJson(it) }
                        sprite.sortingLayer = spriteJson.optInt("sortingLayer", 0)
                        sprite.orderInLayer = spriteJson.optInt("orderInLayer", 0)
                        sprite.tiled = spriteJson.optBoolean("tiled", false)
                        sprite.size = Vec2(
                            spriteJson.optDouble("size", 0.0).toFloat(),
                            spriteJson.optDouble("sizeY", 0.0).toFloat()
                        )
                        renderer.sprite = sprite
                    }
                }
                "ShapeRenderer" -> {
                    val renderer = entity.addComponent<ShapeRenderer>()
                    renderer.enabled = enabled
                    runCatching { renderer.shape = ShapeRenderer.Shape.valueOf(json.optString("shape", "RECT")) }
                    json.optJSONArray("size")?.let { renderer.size = vec2FromJson(it) }
                    json.optJSONObject("color")?.let { renderer.color = colorFromJson(it) }
                    renderer.outline = json.optBoolean("outline", false)
                    renderer.outlineWidth = json.optDouble("outlineWidth", 0.05).toFloat()
                }
                "CameraComponent" -> {
                    val camera = entity.addComponent<CameraComponent>()
                    camera.enabled = enabled
                    camera.isMain = json.optBoolean("isMain", true)
                    camera.orthographicSize = json.optDouble("orthographicSize", 5.0).toFloat()
                    camera.zoom = json.optDouble("zoom", 1.0).toFloat()
                    json.optJSONObject("backgroundColor")?.let { camera.backgroundColor = colorFromJson(it) }
                    camera.followLerp = json.optDouble("followLerp", 6.0).toFloat()
                    camera.useBounds = json.optBoolean("useBounds", false)
                    json.optJSONObject("bounds")?.let { camera.bounds = rectFromJson(it) }
                }
                "RigidBody2D" -> {
                    val body = entity.addComponent<RigidBody2D>()
                    body.enabled = enabled
                    runCatching { body.bodyType = RigidBody2D.BodyType.valueOf(json.optString("bodyType", "DYNAMIC")) }
                    body.mass = json.optDouble("mass", 1.0).toFloat()
                    body.gravityScale = json.optDouble("gravityScale", 1.0).toFloat()
                    body.linearDrag = json.optDouble("linearDrag", 0.0).toFloat()
                    body.angularDrag = json.optDouble("angularDrag", 0.0).toFloat()
                    body.useGravity = json.optBoolean("useGravity", true)
                    body.freezeRotation = json.optBoolean("freezeRotation", false)
                    body.bounciness = json.optDouble("bounciness", 0.0).toFloat()
                    body.friction = json.optDouble("friction", 0.4).toFloat()
                }
                "BoxCollider2D" -> {
                    val collider = entity.addComponent<BoxCollider2D>()
                    collider.enabled = enabled
                    json.optJSONArray("size")?.let { collider.size = vec2FromJson(it) }
                    json.optJSONArray("offset")?.let { collider.offset = vec2FromJson(it) }
                    collider.isTrigger = json.optBoolean("isTrigger", false)
                }
                "CircleCollider2D" -> {
                    val collider = entity.addComponent<CircleCollider2D>()
                    collider.enabled = enabled
                    collider.radius = json.optDouble("radius", 0.5).toFloat()
                    json.optJSONArray("offset")?.let { collider.offset = vec2FromJson(it) }
                    collider.isTrigger = json.optBoolean("isTrigger", false)
                }
                "PolygonCollider2D" -> {
                    val collider = entity.addComponent<PolygonCollider2D>()
                    collider.enabled = enabled
                    collider.isTrigger = json.optBoolean("isTrigger", false)
                    json.optJSONArray("points")?.let { points ->
                        collider.points.clear()
                        for (k in 0 until points.length()) collider.points.add(vec2FromJson(points.getJSONArray(k)))
                    }
                }
                "ParticleSystem" -> {
                    val particles = entity.addComponent<ParticleSystem>()
                    particles.enabled = enabled
                    particles.maxParticles = json.optInt("maxParticles", 200)
                    particles.emissionRate = json.optDouble("emissionRate", 20.0).toFloat()
                    particles.lifetime = json.optDouble("lifetime", 1.0).toFloat()
                    particles.startSpeed = json.optDouble("startSpeed", 2.0).toFloat()
                    particles.startSize = json.optDouble("startSize", 0.25).toFloat()
                    json.optJSONObject("startColor")?.let { particles.startColor = colorFromJson(it) }
                    json.optJSONObject("endColor")?.let { particles.endColor = colorFromJson(it) }
                    particles.gravityModifier = json.optDouble("gravityModifier", 0.0).toFloat()
                    runCatching { particles.shape = ParticleSystem.Shape.valueOf(json.optString("shape", "CONE")) }
                    particles.spreadDegrees = json.optDouble("spreadDegrees", 360.0).toFloat()
                    particles.directionDegrees = json.optDouble("directionDegrees", 90.0).toFloat()
                }
                "Tilemap" -> {
                    val tilemap = entity.addComponent<Tilemap>()
                    tilemap.enabled = enabled
                    json.optJSONArray("tileSize")?.let { tilemap.tileSize = vec2FromJson(it) }
                    tilemap.tilesetName = json.optString("tilesetName", "")
                    tilemap.tilesPerRow = json.optInt("tilesPerRow", 8)
                    tilemap.tileCount = json.optInt("tileCount", 64)
                    tilemap.sortingLayer = json.optInt("sortingLayer", 0)
                    json.optJSONArray("tiles")?.let { tiles ->
                        tilemap.tiles.clear()
                        for (k in 0 until tiles.length()) {
                            val pair = tiles.getJSONArray(k)
                            tilemap.tiles[pair.getLong(0)] = pair.getInt(1)
                        }
                    }
                }
                "Light2D" -> {
                    val light = entity.addComponent<Light2D>()
                    light.enabled = enabled
                    runCatching { light.lightType = Light2D.LightType.valueOf(json.optString("lightType", "POINT")) }
                    light.intensity = json.optDouble("intensity", 1.0).toFloat()
                    light.radius = json.optDouble("radius", 5.0).toFloat()
                    json.optJSONObject("color")?.let { light.color = colorFromJson(it) }
                    light.falloff = json.optDouble("falloff", 1.5).toFloat()
                    light.direction = json.optDouble("direction", 90.0).toFloat()
                    light.coneAngle = json.optDouble("coneAngle", 60.0).toFloat()
                }
                "Animator" -> {
                    val animator = entity.addComponent<Animator>()
                    animator.enabled = enabled
                    animator.controllerName = json.optString("controllerName", "")
                    animator.speed = json.optDouble("speed", 1.0).toFloat()
                    animator.loop = json.optBoolean("loop", true)
                }
                "AudioSource" -> {
                    val audio = entity.addComponent<AudioSource>()
                    audio.enabled = enabled
                    audio.clipName = json.optString("clipName", "")
                    audio.volume = json.optDouble("volume", 1.0).toFloat()
                    audio.pitch = json.optDouble("pitch", 1.0).toFloat()
                    audio.loop = json.optBoolean("loop", false)
                    audio.playOnAwake = json.optBoolean("playOnAwake", true)
                }
                "WorldText" -> {
                    val text = entity.addComponent<WorldText>()
                    text.enabled = enabled
                    text.text = json.optString("text", "Text")
                    text.fontSize = json.optDouble("fontSize", 32.0).toFloat()
                    json.optJSONObject("color")?.let { text.color = colorFromJson(it) }
                    runCatching { text.alignment = WorldText.TextAlign.valueOf(json.optString("alignment", "CENTER")) }
                }
                "Canvas" -> {
                    val canvas = entity.addComponent<Canvas>()
                    canvas.enabled = enabled
                    runCatching { canvas.renderMode = Canvas.RenderMode.valueOf(json.optString("renderMode", "SCREEN_SPACE_OVERLAY")) }
                    canvas.sortingOrder = json.optInt("sortingOrder", 0)
                    json.optJSONArray("referenceSize")?.let { canvas.referenceSize = vec2FromJson(it) }
                }
                "RectTransform" -> {
                    val rect = entity.addComponent<RectTransform>()
                    rect.enabled = enabled
                    json.optJSONArray("anchoredPosition")?.let { rect.anchoredPosition = vec2FromJson(it) }
                    json.optJSONArray("sizeDelta")?.let { rect.sizeDelta = vec2FromJson(it) }
                    json.optJSONArray("anchorMin")?.let { rect.anchorMin = vec2FromJson(it) }
                    json.optJSONArray("anchorMax")?.let { rect.anchorMax = vec2FromJson(it) }
                    json.optJSONArray("pivot")?.let { rect.pivot = vec2FromJson(it) }
                }
                "Script" -> {
                    val scriptName = json.optString("scriptName", "")
                    val script = com.pix2d.engine.scripting.ScriptRegistry.builtIn.create(scriptName)
                    if (script != null) {
                        val holder = entity.addComponent<ScriptHolder>()
                        holder.script = script
                        holder.enabled = enabled
                    } else {
                        val missing = entity.addComponent<ScriptComponent>()
                        missing.scriptName = scriptName
                    }
                }
                "ScriptComponent" -> {
                    val scriptComponent = entity.addComponent<ScriptComponent>()
                    scriptComponent.enabled = enabled
                    scriptComponent.scriptName = json.optString("scriptName", "")
                    json.optJSONObject("variables")?.let { variables ->
                        variables.keys().forEach { key -> scriptComponent.variables[key] = variables.get(key).toString() }
                    }
                }
                "TriggerArea" -> {
                    val trigger = entity.addComponent<TriggerArea>()
                    trigger.enabled = enabled
                    json.optJSONArray("size")?.let { trigger.size = vec2FromJson(it) }
                    trigger.targetTag = json.optString("targetTag", "Player")
                }
                "DamageSource" -> {
                    val damage = entity.addComponent<DamageSource>()
                    damage.enabled = enabled
                    damage.damage = json.optDouble("damage", 10.0).toFloat()
                }
                "PrefabInstance" -> {
                    val prefab = entity.addComponent<PrefabInstance>()
                    prefab.enabled = enabled
                    prefab.prefabPath = json.optString("prefabPath", "")
                }
            }
        }

        // ---------------------------------------------------- json helpers
        fun vec2ToJson(v: Vec2): JSONArray = JSONArray().put(v.x.toDouble()).put(v.y.toDouble())
        fun vec2FromJson(array: JSONArray): Vec2 =
            Vec2(array.getDouble(0).toFloat(), array.getDouble(1).toFloat())
        fun colorToJson(c: Color): JSONObject = JSONObject()
            .put("r", c.r.toDouble()).put("g", c.g.toDouble())
            .put("b", c.b.toDouble()).put("a", c.a.toDouble())
        fun colorFromJson(json: JSONObject): Color = Color(
            json.optDouble("r", 1.0).toFloat(), json.optDouble("g", 1.0).toFloat(),
            json.optDouble("b", 1.0).toFloat(), json.optDouble("a", 1.0).toFloat()
        )
        fun rectToJson(r: Rect): JSONObject = JSONObject()
            .put("x", r.x.toDouble()).put("y", r.y.toDouble())
            .put("width", r.width.toDouble()).put("height", r.height.toDouble())
        fun rectFromJson(json: JSONObject): Rect = Rect(
            json.optDouble("x", 0.0).toFloat(), json.optDouble("y", 0.0).toFloat(),
            json.optDouble("width", 1.0).toFloat(), json.optDouble("height", 1.0).toFloat()
        )
    }
}

/** Keeps track of loaded scenes and the active one. */
object SceneManager {
    private val loadedScenes = LinkedHashMap<String, Scene>()
    var activeScene: Scene? = null
        private set
    var onSceneLoaded: ((Scene) -> Unit)? = null
    var onSceneUnloaded: ((Scene) -> Unit)? = null

    fun setActive(scene: Scene) {
        activeScene?.let { onSceneUnloaded?.invoke(it) }
        activeScene = scene
        loadedScenes[scene.name] = scene
        onSceneLoaded?.invoke(scene)
    }

    fun loadScene(scene: Scene): Scene { setActive(scene); return scene }

    fun loadSceneFromJson(json: JSONObject): Scene {
        val scene = Scene.fromJson(json)
        setActive(scene)
        return scene
    }

    fun createNewScene(name: String): Scene {
        val scene = Scene(name)
        setActive(scene)
        return scene
    }

    fun getScene(name: String): Scene? = loadedScenes[name]
    fun getLoadedScenes(): List<Scene> = loadedScenes.values.toList()
    fun getActive(): Scene? = activeScene

    fun reloadActive() {
        val scene = activeScene ?: return
        onSceneLoaded?.invoke(scene)
    }

    fun unload(name: String) {
        val scene = loadedScenes.remove(name)
        if (scene === activeScene) activeScene = null
        scene?.let { onSceneUnloaded?.invoke(it) }
    }

    fun clear() {
        loadedScenes.clear()
        activeScene = null
    }
}
