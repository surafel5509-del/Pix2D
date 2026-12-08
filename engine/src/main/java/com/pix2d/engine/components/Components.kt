package com.pix2d.engine.components

import com.pix2d.engine.animation.AnimationClip
import com.pix2d.engine.ecs.Component
import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.Mat4
import com.pix2d.engine.math.MathUtils
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2
import com.pix2d.engine.renderer.Texture

/**
 * Transform drives everything renderable. Positions are in world units.
 * A Transform takes its world position from its parents (like Unity).
 */
class Transform : Component() {
    var position: Vec2 = Vec2.ZERO
    var rotation: Float = 0f
    var scale: Vec2 = Vec2.ONE
    /** Z ordering hint, used when no sorting layer is given. */
    var depth: Float = 0f

    val worldPosition: Vec2 get() = entity?.getWorldPosition() ?: position
    val forward: Vec2 get() = Vec2.fromAngle(rotation)
    val right: Vec2 get() = Vec2.fromAngle(rotation + 90f)

    fun getWorldMatrix(): Mat4 {
        val scaleMatrix = Mat4.createTRS(worldPosition, rotation, scale)
        return scaleMatrix
    }

    /** Full matrix including parent rotation / scale. */
    fun getWorldMatrixFull(): Mat4 {
        var m = Mat4.createTRS(position, rotation, scale)
        var p = entity?.parent
        while (p != null) {
            val t = p.getComponent<Transform>()
            if (t != null) m = Mat4.createTRS(t.position, t.rotation, t.scale).multiply(m)
            p = p.parent
        }
        return m
    }

    fun translate(delta: Vec2) { position = position + delta }
    fun translate(x: Float, y: Float) { position = Vec2(position.x + x, position.y + y) }
    fun rotate(degrees: Float) { rotation = MathUtils.wrap(rotation + degrees, -180f, 180f) }
    fun setPosition(x: Float, y: Float) { position = Vec2(x, y) }
    fun lookAt(target: Vec2) {
        val dir = target - position
        if (!dir.isZero()) rotation = dir.angleDegrees()
    }
    fun lookAtSmooth(target: Vec2, speed: Float, dt: Float) {
        val dir = target - position
        if (dir.isZero()) return
        rotation = MathUtils.angleLerp(rotation, dir.angleDegrees(), (speed * dt).coerceIn(0f, 1f))
    }
    fun setScale(s: Float) { scale = Vec2(s, s) }
    fun copyFrom(other: Transform) {
        position = other.position.copyVec(); rotation = other.rotation; scale = other.scale.copyVec()
    }
    fun reset() { position = Vec2.ZERO; rotation = 0f; scale = Vec2.ONE }
}

/** Sprite asset description. Pixels are sliced by [uvRect] for spritesheets. */
data class Sprite(
    var texture: Texture? = null,
    var texturePath: String = "",
    var color: Color = Color.WHITE,
    var flipX: Boolean = false,
    var flipY: Boolean = false,
    var pivot: Vec2 = Vec2(0.5f, 0.5f),
    var pixelsPerUnit: Float = 100f,
    var uvRect: Rect = Rect(0f, 0f, 1f, 1f),
    var sortingLayer: Int = 0,
    var orderInLayer: Int = 0,
    var tiled: Boolean = false,
    /** Explicit size in world units; when zero the size is derived from the texture. */
    var size: Vec2 = Vec2.ZERO
) {
    val widthInUnits: Float
        get() = (if (size.x > 0f) size.x * pixelsPerUnit else (texture?.width ?: 100).toFloat() * uvRect.width) / pixelsPerUnit
    val heightInUnits: Float
        get() = (if (size.y > 0f) size.y * pixelsPerUnit else (texture?.height ?: 100).toFloat() * uvRect.height) / pixelsPerUnit
}

class SpriteRenderer : Component() {
    var sprite: Sprite? = null
    var size: Vec2 = Vec2(1f, 1f)
    var material: String = "Default-Sprite"
    var drawMode: DrawMode = DrawMode.SIMPLE
    var tileSize: Vec2 = Vec2(1f, 1f)
    var castShadows: Boolean = false
    var flipX: Boolean get() = sprite?.flipX ?: false; set(v) { sprite?.flipX = v }
    var flipY: Boolean get() = sprite?.flipY ?: false; set(v) { sprite?.flipY = v }
    var color: Color get() = sprite?.color ?: Color.WHITE; set(v) { sprite?.color = v }
    var sortingLayer: Int get() = sprite?.sortingLayer ?: 0; set(v) { sprite?.sortingLayer = v }
    var orderInLayer: Int get() = sprite?.orderInLayer ?: 0; set(v) { sprite?.orderInLayer = v }

    enum class DrawMode { SIMPLE, SLICED, TILED }

    fun setSprite(texture: Texture, color: Color = Color.WHITE) {
        sprite = Sprite(texture = texture, color = color)
    }
    fun setSprite(tex: Texture?, path: String, color: Color = Color.WHITE) {
        sprite = Sprite(texture = tex, texturePath = path, color = color)
    }
    fun getEffectiveSize(): Vec2 = if (size.isZero()) {
        val s = sprite
        if (s != null) Vec2(s.widthInUnits, s.heightInUnits) else Vec2.ONE
    } else size
    fun setSortingOrder(layer: Int, order: Int) { sortingLayer = layer; orderInLayer = order }
}

class CameraComponent : Component() {
    var isMain: Boolean = false
    var orthographicSize: Float = 5f
    var zoom: Float = 1f
    var backgroundColor: Color = Color(0.08f, 0.09f, 0.13f, 1f)
    var orthographic: Boolean = true
    var nearClip: Float = -1f
    var farClip: Float = 100f
    var followTarget: Entity? = null
    var followLerp: Float = 6f
    var followOffset: Vec2 = Vec2.ZERO
    var bounds: Rect? = null
    var useBounds: Boolean = false
    var viewportRect: Rect = Rect(0f, 0f, 1f, 1f)

    var shakeAmount: Float = 0f
    private var shakeTime: Float = 0f
    private var shakeDuration: Float = 0f

    fun shake(amount: Float, duration: Float) {
        shakeAmount = amount; shakeDuration = duration; shakeTime = duration
    }

    fun getShakeOffset(): Vec2 {
        if (shakeAmount <= 0f || shakeDuration <= 0f) return Vec2.ZERO
        val falloff = (shakeTime / shakeDuration).coerceIn(0f, 1f)
        return Vec2(
            MathUtils.random(-shakeAmount, shakeAmount) * falloff,
            MathUtils.random(-shakeAmount, shakeAmount) * falloff
        )
    }

    override fun lateUpdate(dt: Float) {
        if (shakeTime > 0f) {
            shakeTime -= dt
            if (shakeTime <= 0f) shakeAmount = 0f
        }
        val target = followTarget ?: return
        val targetTransform = target.getComponent<Transform>() ?: return
        val camTransform = entity?.getComponent<Transform>() ?: return
        val desired = targetTransform.position + followOffset
        val t = (followLerp * dt).coerceIn(0f, 1f)
        val smoothed = camTransform.position.lerp(desired, t)
        camTransform.position = if (useBounds && bounds != null) {
            val halfW = orthographicSize * (targetTransform.scale.x) * 0.5f
            val b = bounds!!
            Vec2(
                smoothed.x.coerceIn(b.left + halfW, (b.right - halfW).coerceAtLeast(b.left + halfW)),
                smoothed.y.coerceIn(b.bottom + halfW, (b.top - halfW).coerceAtLeast(b.bottom + halfW))
            )
        } else smoothed
    }

    /** World rect currently visible. */
    fun getViewRect(aspect: Float): Rect {
        val halfH = orthographicSize / zoom.coerceAtLeast(0.0001f)
        val halfW = halfH * aspect
        val center = entity?.getComponent<Transform>()?.worldPosition ?: Vec2.ZERO
        return Rect(center.x - halfW, center.y - halfH, halfW * 2f, halfH * 2f)
    }
}

class RigidBody2D : Component() {
    var bodyType: BodyType = BodyType.DYNAMIC
    var velocity: Vec2 = Vec2.ZERO
    var angularVelocity: Float = 0f
    var mass: Float = 1f
    var gravityScale: Float = 1f
    var linearDrag: Float = 0f
    var angularDrag: Float = 0f
    var useGravity: Boolean = true
    var freezeRotation: Boolean = false
    var freezePositionX: Boolean = false
    var freezePositionY: Boolean = false
    var isSleeping: Boolean = false
    var bounciness: Float = 0f
    var friction: Float = 0.4f
    var collisionDetection: CollisionDetection = CollisionDetection.DISCRETE
    var info: String = ""

    enum class BodyType { DYNAMIC, KINEMATIC, STATIC }
    enum class CollisionDetection { DISCRETE, CONTINUOUS }

    val isDynamic: Boolean get() = bodyType == BodyType.DYNAMIC

    /**
     * True while the physics solver sees another collider directly beneath this
     * body. Written by [com.pix2d.engine.physics.PhysicsWorld] every step.
     */
    var isGrounded: Boolean = false
    val isStatic: Boolean get() = bodyType == BodyType.STATIC

    fun addForce(force: Vec2) { if (isDynamic) velocity = velocity + force / mass.coerceAtLeast(0.0001f) }
    fun addImpulse(impulse: Vec2) { if (isDynamic) velocity = velocity + impulse / mass.coerceAtLeast(0.0001f) }
    fun addTorque(torque: Float) { if (isDynamic && !freezeRotation) angularVelocity += torque / mass.coerceAtLeast(0.0001f) }
    fun movePosition(position: Vec2) { entity?.getComponent<Transform>()?.position = position }
    fun moveRotation(rotation: Float) { entity?.getComponent<Transform>()?.rotation = rotation }
    fun stop() { velocity = Vec2.ZERO; angularVelocity = 0f }
    fun getSpeed(): Float = velocity.length()

    override fun onAttach() { mass = mass.coerceAtLeast(0.0001f) }

    override fun fixedUpdate(dt: Float) {
        if (!isDynamic || isSleeping) return
        val t = entity?.getComponent<Transform>() ?: return
        velocity *= (1f - linearDrag.coerceIn(0f, 1f) * dt).coerceAtLeast(0f)
        if (!freezeRotation) t.rotation += angularVelocity * dt
    }
}

abstract class Collider2D : Component() {
    var isTrigger: Boolean = false
    var offset: Vec2 = Vec2.ZERO
    var isSolid: Boolean = true
    var layerMask: Int = -1
    abstract fun getBounds(transform: Transform): Rect
    abstract fun containsPoint(point: Vec2, transform: Transform): Boolean
    open fun getCenter(transform: Transform): Vec2 = transform.worldPosition + offset
}

class BoxCollider2D : Collider2D() {
    var size: Vec2 = Vec2.ONE
    var edgeRadius: Float = 0f
    override fun getBounds(transform: Transform): Rect {
        val center = getCenter(transform)
        val s = Vec2(size.x * kotlin.math.abs(transform.scale.x), size.y * kotlin.math.abs(transform.scale.y))
        return Rect.fromCenter(center, s)
    }
    override fun containsPoint(point: Vec2, transform: Transform): Boolean = getBounds(transform).contains(point)
}

class CircleCollider2D : Collider2D() {
    var radius: Float = 0.5f
    override fun getBounds(transform: Transform): Rect {
        val center = getCenter(transform)
        val r = radius * kotlin.math.abs(transform.scale.x)
        return Rect(center.x - r, center.y - r, r * 2f, r * 2f)
    }
    override fun containsPoint(point: Vec2, transform: Transform): Boolean {
        val center = getCenter(transform)
        return point.distanceSquared(center) <= radius * radius * transform.scale.x * transform.scale.x
    }
}

class PolygonCollider2D : Collider2D() {
    var points: MutableList<Vec2> = mutableListOf(
        Vec2(-0.5f, -0.5f), Vec2(0.5f, -0.5f), Vec2(0.5f, 0.5f), Vec2(-0.5f, 0.5f)
    )
    fun getWorldPoints(transform: Transform): List<Vec2> =
        points.map { (it + offset) * transform.scale + transform.worldPosition }
    override fun getBounds(transform: Transform): Rect {
        val world = getWorldPoints(transform)
        if (world.isEmpty()) return Rect()
        val minX = world.minOf { it.x }; val maxX = world.maxOf { it.x }
        val minY = world.minOf { it.y }; val maxY = world.maxOf { it.y }
        return Rect(minX, minY, maxX - minX, maxY - minY)
    }
    override fun containsPoint(point: Vec2, transform: Transform): Boolean =
        MathUtils.pointInPolygon(point, getWorldPoints(transform))
}

/** Sprite animation state machine. */
class Animator : Component() {
    var controllerName: String = ""
    var currentClip: AnimationClip? = null
    var speed: Float = 1f
    var loop: Boolean = true
    var isPlaying: Boolean = false
    var updateMode: UpdateMode = UpdateMode.NORMAL
    var time: Float = 0f
    val clips: MutableMap<String, AnimationClip> = LinkedHashMap()
    val parameters: MutableMap<String, Any> = LinkedHashMap()
    var onClipFinished: ((AnimationClip) -> Unit)? = null

    enum class UpdateMode { NORMAL, FIXED, UNSCALED }

    fun addClip(clip: AnimationClip) { clips[clip.name] = clip }
    fun play(clip: AnimationClip) {
        currentClip = clip; time = 0f; isPlaying = true
        applyFrame(0f)
    }
    fun play(clipName: String): Boolean {
        val clip = clips[clipName] ?: return false
        play(clip); return true
    }
    fun stop() { isPlaying = false }
    fun pause() { isPlaying = false }
    fun resume() { isPlaying = true }
    fun setTrigger(name: String) { parameters[name] = true }
    fun setFloat(name: String, v: Float) { parameters[name] = v }
    fun setBool(name: String, v: Boolean) { parameters[name] = v }
    fun getBool(name: String): Boolean = parameters[name] as? Boolean ?: false
    fun getFloat(name: String): Float = parameters[name] as? Float ?: 0f

    private fun applyFrame(t: Float) {
        val clip = currentClip ?: return
        val frame = clip.getFrameAt(t) ?: return
        val renderer = entity?.getComponent<SpriteRenderer>() ?: return
        if (frame.texture != null) {
            val sprite = renderer.sprite ?: Sprite(frame.texture)
            sprite.texture = frame.texture
            sprite.uvRect = frame.uvRect
            renderer.sprite = sprite
        }
    }

    override fun update(dt: Float) {
        if (updateMode == UpdateMode.FIXED) return
        tick(dt)
    }
    override fun fixedUpdate(dt: Float) {
        if (updateMode == UpdateMode.FIXED) tick(dt)
    }

    private fun tick(dt: Float) {
        if (!isPlaying) return
        val clip = currentClip ?: return
        time += dt * speed * (if (updateMode == UpdateMode.UNSCALED) 1f else 1f)
        if (time >= clip.duration) {
            if (loop) {
                time = if (clip.duration > 0f) time % clip.duration else 0f
            } else {
                time = clip.duration
                isPlaying = false
                onClipFinished?.invoke(clip)
            }
        }
        applyFrame(time)
    }
}

class AudioSource : Component() {
    var clipName: String = ""
    var volume: Float = 1f
    var pitch: Float = 1f
    var loop: Boolean = false
    var playOnAwake: Boolean = true
    var isPlaying: Boolean = false
    var spatialBlend: Float = 0f
    var priority: Int = 128
    var minDistance: Float = 1f
    var maxDistance: Float = 20f

    fun play() { isPlaying = true }
    fun stop() { isPlaying = false }
    fun pause() { isPlaying = false }
    override fun onAttach() { if (playOnAwake) isPlaying = true }
}

class ParticleSystem : Component() {
    var maxParticles: Int = 200
    var emissionRate: Float = 20f
    var lifetime: Float = 1f
    var startSpeed: Float = 2f
    var startSize: Float = 0.25f
    var endSize: Float = 0f
    var startColor: Color = Color(1f, 0.85f, 0.4f, 1f)
    var endColor: Color = Color(0f, 0f, 0f, 0f)
    var gravityModifier: Float = 0f
    var damping: Float = 0f
    var duration: Float = 0f
    var isPlaying: Boolean = true
    var looping: Boolean = true
    var shape: Shape = Shape.CONE
    var shapeRadius: Float = 0.5f
    var spreadDegrees: Float = 360f
    var directionDegrees: Float = 90f
    var sizeOverLifetime: Boolean = true
    var renderMode: RenderMode = RenderMode.BILLBOARD

    enum class Shape { POINT, CIRCLE, BOX, CONE }
    enum class RenderMode { BILLBOARD, STRETCHED }

    data class Particle(
        var position: Vec2,
        var velocity: Vec2,
        var life: Float,
        var maxLife: Float,
        var size: Float,
        var color: Color,
        var rotation: Float = 0f
    )

    val particles: MutableList<Particle> = mutableListOf()
    private var emitAccumulator = 0f
    private var elapsed = 0f

    fun play() { isPlaying = true; elapsed = 0f }
    fun stop() { isPlaying = false }
    fun clear() { particles.clear() }
    fun emit(count: Int) { repeat(count) { emitParticle() } }

    override fun update(dt: Float) {
        elapsed += dt
        if (isPlaying && (looping || elapsed <= duration || duration == 0f)) {
            emitAccumulator += emissionRate * dt
            var guard = 0
            while (emitAccumulator >= 1f && guard < 64) {
                emitParticle(); emitAccumulator -= 1f; guard++
            }
        }
        val iterator = particles.iterator()
        while (iterator.hasNext()) {
            val p = iterator.next()
            p.life -= dt
            if (p.life <= 0f) { iterator.remove(); continue }
            p.velocity = Vec2(p.velocity.x, p.velocity.y - 9.81f * gravityModifier * dt)
            if (damping > 0f) p.velocity *= (1f - damping.coerceAtMost(1f) * dt).coerceAtLeast(0f)
            p.position = p.position + p.velocity * dt
            p.rotation += dt * 45f
            val t = 1f - (p.life / p.maxLife).coerceIn(0f, 1f)
            p.color = startColor.lerp(endColor, t)
            if (sizeOverLifetime) p.size = MathUtils.lerp(startSize, endSize, t)
        }
    }

    private fun emitParticle() {
        if (particles.size >= maxParticles) return
        val t = entity?.getComponent<Transform>() ?: return
        val spawnPos = when (shape) {
            Shape.POINT -> t.worldPosition
            Shape.CIRCLE -> t.worldPosition + MathUtils.randomPointInCircle(shapeRadius)
            Shape.BOX -> t.worldPosition + Vec2(
                MathUtils.random(-shapeRadius, shapeRadius),
                MathUtils.random(-shapeRadius, shapeRadius)
            )
            Shape.CONE -> t.worldPosition
        }
        val angle = if (shape == Shape.CONE) directionDegrees + MathUtils.random(-spreadDegrees / 2f, spreadDegrees / 2f)
        else MathUtils.random(0f, 360f)
        val speed = MathUtils.random(startSpeed * 0.6f, startSpeed * 1.4f)
        val velocity = Vec2.fromAngle(angle, speed) + t.forward * 0f
        particles.add(
            Particle(spawnPos, velocity, lifetime, lifetime,
                startSize * MathUtils.random(0.7f, 1.3f), startColor, MathUtils.random(0f, 360f))
        )
    }
}

/** Tile grid with a tileset sprite sheet. Tile index 0 = empty. */
class Tilemap : Component() {
    var tileSize: Vec2 = Vec2.ONE
    var tilesetName: String = ""
    var tilesPerRow: Int = 8
    var tileCount: Int = 64
    var allowMultipleTilesets: Boolean = false
    var color: Color = Color.WHITE
    var sortingLayer: Int = 0
    val tiles: MutableMap<Long, Int> = LinkedHashMap()

    fun key(x: Int, y: Int): Long = (x.toLong() shl 32) xor (y.toLong() and 0xFFFFFFFFL)
    fun setTile(x: Int, y: Int, id: Int) {
        if (id <= 0) tiles.remove(key(x, y)) else tiles[key(x, y)] = id
    }
    fun getTile(x: Int, y: Int): Int = tiles[key(x, y)] ?: 0
    fun clear() { tiles.clear() }
    fun fill(x0: Int, y0: Int, x1: Int, y1: Int, id: Int) {
        for (y in minOf(y0, y1)..maxOf(y0, y1)) for (x in minOf(x0, x1)..maxOf(x0, x1)) setTile(x, y, id)
    }
    fun decodeX(k: Long): Int = (k shr 32).toInt()
    fun decodeY(k: Long): Int = (k and 0xFFFFFFFFL).toInt()
    fun getUv(id: Int): Rect {
        if (id <= 0) return Rect(0f, 0f, 0f, 0f)
        val index = (id - 1).coerceAtLeast(0)
        val col = index % tilesPerRow
        val row = index / tilesPerRow
        val totalRows = (tileCount + tilesPerRow - 1) / tilesPerRow
        val w = 1f / tilesPerRow
        val h = 1f / totalRows
        return Rect(col * w, 1f - (row + 1) * h, w, h)
    }
}

class Light2D : Component() {
    var lightType: LightType = LightType.POINT
    var intensity: Float = 1f
    var radius: Float = 5f
    var color: Color = Color(1f, 0.95f, 0.8f, 1f)
    var falloff: Float = 1.5f
    var direction: Float = 90f
    var coneAngle: Float = 60f
    var castsShadows: Boolean = false
    enum class LightType { POINT, SPOT, DIRECTIONAL, AMBIENT }
}

/** Android side UI canvas rendered by the engine UI layer. */
class Canvas : Component() {
    var renderMode: RenderMode = RenderMode.SCREEN_SPACE_OVERLAY
    var sortingOrder: Int = 0
    var scaleMode: ScaleMode = ScaleMode.SCALE_WITH_SCREEN
    var referenceSize: Vec2 = Vec2(1080f, 1920f)
    var uiScale: Float = 1f
    enum class RenderMode { SCREEN_SPACE_OVERLAY, SCREEN_SPACE_CAMERA, WORLD_SPACE }
    enum class ScaleMode { CONSTANT_PIXEL, SCALE_WITH_SCREEN, CONSTANT_PHYSICAL }
}

class RectTransform : Component() {
    var anchorMin: Vec2 = Vec2(0.5f, 0.5f)
    var anchorMax: Vec2 = Vec2(0.5f, 0.5f)
    var pivot: Vec2 = Vec2(0.5f, 0.5f)
    var anchoredPosition: Vec2 = Vec2.ZERO
    var sizeDelta: Vec2 = Vec2(100f, 100f)
    var offsetMin: Vec2 = Vec2.ZERO
    var offsetMax: Vec2 = Vec2.ZERO
    fun setAnchors(minAnchor: Vec2, maxAnchor: Vec2) { anchorMin = minAnchor; anchorMax = maxAnchor }
    fun setSize(w: Float, h: Float) { sizeDelta = Vec2(w, h) }
    fun setPosition(x: Float, y: Float) { anchoredPosition = Vec2(x, y) }
}

/** Trait component: binds a [com.pix2d.engine.scripting.GameScript] by name. */
class ScriptComponent : Component() {
    var scriptName: String = ""
    var scriptEnabled: Boolean = true
    val variables: MutableMap<String, String> = LinkedHashMap()
    var instance: Any? = null
    var runtimeError: String? = null
    override val typeName: String get() = if (scriptName.isBlank()) "Script" else "Script ($scriptName)"
}

/** Marks an entity as a prefab root so the editor can save it back to disk. */
class PrefabInstance : Component() {
    var prefabPath: String = ""
    var prefabId: String = ""
}

/** Simple gameplay trigger volume that reports enter/exit to scripts. */
class TriggerArea : Component() {
    var size: Vec2 = Vec2(2f, 2f)
    var targetTag: String = "Player"
    var entered: MutableSet<Int> = mutableSetOf()
}

/** Visual helper that draws a solid colored box (used for placeholders, UI and gizmos in games). */
class ShapeRenderer : Component() {
    var shape: Shape = Shape.RECT
    var size: Vec2 = Vec2.ONE
    var color: Color = Color.WHITE
    var outline: Boolean = false
    var outlineWidth: Float = 0.05f
    var filled: Boolean = true
    var segments: Int = 24
    enum class Shape { RECT, CIRCLE, TRIANGLE, LINE }
}

/** Attaches a text label drawn in world space (game-over text, damage numbers, etc). */
class WorldText : Component() {
    var text: String = "Text"
    var fontSize: Float = 32f
    var color: Color = Color.WHITE
    var alignment: TextAlign = TextAlign.CENTER
    var pixelsPerUnit: Float = 100f
    var sortingLayer: Int = 100
    enum class TextAlign { LEFT, CENTER, RIGHT }
}

/** Animates a sprite's tint/alpha/size by curve. Simple but handy for juice. */
class SpriteEffects : Component() {
    var flashOnHit: Boolean = false
    var flashColor: Color = Color.RED
    var flashDuration: Float = 0.12f
    var bobAmplitude: Float = 0f
    var bobSpeed: Float = 1f
    var pulseScale: Float = 0f
    var rotateSpeed: Float = 0f
    private var flashTimer = 0f
    private var baseScale: Vec2? = null
    private var bobTime = 0f

    fun flash() { flashTimer = flashDuration }

    override fun onAttach() { baseScale = entity?.getComponent<Transform>()?.scale?.copyVec() }

    override fun update(dt: Float) {
        val renderer = entity?.getComponent<SpriteRenderer>() ?: return
        val t = entity?.getComponent<Transform>() ?: return
        if (flashTimer > 0f) {
            flashTimer -= dt
            renderer.color = flashColor
            if (flashTimer <= 0f) renderer.color = Color.WHITE
        }
        if (bobAmplitude > 0f) {
            bobTime += dt * bobSpeed
            val offset = kotlin.math.sin(bobTime * 3.14159f) * bobAmplitude
            if (baseScale == null) baseScale = t.scale.copyVec()
        }
        if (pulseScale > 0f) {
            bobTime += dt * bobSpeed
            val s = 1f + kotlin.math.sin(bobTime * 4f) * pulseScale
            val base = baseScale ?: t.scale.copyVec()
            t.scale = base * s
        }
        if (rotateSpeed != 0f) t.rotation += rotateSpeed * dt
    }
}
