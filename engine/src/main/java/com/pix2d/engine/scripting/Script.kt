package com.pix2d.engine.scripting

import com.pix2d.engine.components.Animator
import com.pix2d.engine.components.RigidBody2D
import com.pix2d.engine.components.SpriteRenderer
import com.pix2d.engine.components.Transform
import com.pix2d.engine.core.Engine
import com.pix2d.engine.core.Time
import com.pix2d.engine.ecs.Component
import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.input.Input
import com.pix2d.engine.input.KeyCode
import com.pix2d.engine.math.MathUtils
import com.pix2d.engine.math.Vec2

/**
 * Base class for gameplay scripts, modelled on Unity's MonoBehaviour.
 * Scripts are plain Kotlin classes; the editor binds them to entities by name.
 */
abstract class GameScript {
    lateinit var entity: Entity
    val transform: Transform get() = entity.getComponent() ?: entity.addComponent()
    val gameObject: Entity get() = entity
    var enabled: Boolean = true
    var isStarted: Boolean = false

    open fun onCreate() {}
    open fun onStart() {}
    open fun onEnable() {}
    open fun onDisable() {}
    open fun onUpdate(dt: Float) {}
    open fun onFixedUpdate(dt: Float) {}
    open fun onLateUpdate(dt: Float) {}
    open fun onDestroy() {}
    open fun onDrawGizmos() {}

    open fun onCollisionEnter2D(other: Entity) {}
    open fun onCollisionStay2D(other: Entity) {}
    open fun onCollisionExit2D(other: Entity) {}
    open fun onTriggerEnter2D(other: Entity) {}
    open fun onTriggerStay2D(other: Entity) {}
    open fun onTriggerExit2D(other: Entity) {}
    open fun onMouseDown() {}
    open fun onMouseUp() {}
    open fun onMouseDrag() {}
    open fun onTouchBegan(touchId: Int, position: Vec2) {}
    open fun onTouchMoved(touchId: Int, position: Vec2) {}
    open fun onTouchEnded(touchId: Int, position: Vec2) {}

    // -------------------------------------------------------------- helpers

    inline fun <reified T : Component> getComponent(): T? = entity.getComponent<T>()
    inline fun <reified T : Component> addComponent(): T = entity.addComponent<T>()
    inline fun <reified T : Component> requireComponent(): T =
        entity.getComponent<T>() ?: throw IllegalStateException(
            "${entity.name} is missing component ${T::class.java.simpleName}"
        )

    val rigidbody: RigidBody2D? get() = entity.getComponent()
    val spriteRenderer: SpriteRenderer? get() = entity.getComponent()
    val animator: Animator? get() = entity.getComponent()

    fun playAnimation(clipName: String) { animator?.play(clipName) }
    fun playSound(name: String, volume: Float = 1f) { Engine.audio?.playSfx(name, volume) }
    fun playMusic(name: String, loop: Boolean = true) { Engine.audio?.playMusic(name, loop) }

    fun log(message: String) { com.pix2d.engine.utils.Logger.i("${entity.name}: $message") }

    fun findEntity(name: String): Entity? = Engine.world?.find(name)
    fun findEntitiesWithTag(tag: String): List<Entity> = Engine.world?.findByTag(tag) ?: emptyList()
    fun findEntitiesWithTag(tag: String, maxResults: Int): List<Entity> =
        (Engine.world?.findByTag(tag) ?: emptyList()).take(maxResults)

    fun destroyEntity(target: Entity) { target.destroy() }
    fun destroySelf(delay: Float = 0f) {
        val target = entity
        if (delay <= 0f) target.destroy()
        else Engine.scheduleTimer(delay) { target.destroy() }
    }

    fun instantiate(original: Entity, position: Vec2? = null): Entity? {
        val scene = Engine.scene ?: return null
        val copy = scene.world.instantiate(original)
        if (position != null) copy.transform.position = position
        return copy
    }

    fun isKeyDown(key: KeyCode): Boolean = Input.isKeyDown(key)
    fun isKeyPressed(key: KeyCode): Boolean = Input.isKeyPressed(key)
    fun isKeyReleased(key: KeyCode): Boolean = Input.isKeyReleased(key)
    fun touchCount(): Int = Input.touchCount
    fun getTouch(id: Int): com.pix2d.engine.input.Touch? = Input.getTouch(id)
    fun isButtonPressed(button: String): Boolean = Input.isPressedButton(button)
    fun axis(axisName: String = "Horizontal"): Float = Input.getAxis(axisName)

    fun worldMousePosition(): Vec2 = Engine.screenToWorld(Input.mousePosition)
    fun time(): Float = Time.time
    fun deltaTime(): Float = Time.deltaTime
    fun randomRange(minValue: Float, maxValue: Float): Float = MathUtils.random(minValue, maxValue)
    fun randomSign(): Float = if (MathUtils.chance(0.5f)) 1f else -1f

    /** Simple countdown timer that ticks in update. */
    internal var timerValue: Float = 0f
    internal var timerCallback: (() -> Unit)? = null
    fun setTimer(seconds: Float, callback: () -> Unit) { timerValue = seconds; timerCallback = callback }
    fun cancelTimer() { timerValue = 0f; timerCallback = null }
    internal fun updateTimer(dt: Float) {
        if (timerValue <= 0f) return
        timerValue -= dt
        if (timerValue <= 0f) {
            val cb = timerCallback
            timerCallback = null
            cb?.invoke()
        }
    }
}

/** Empty script used when a ScriptHolder is created before a script is bound. */
class PlaceholderScript : GameScript()

/** Runs a [GameScript] instance attached to an entity. */
class ScriptHolder(var script: GameScript) : Component() {
    constructor() : this(PlaceholderScript())

    var hasStarted: Boolean = false
    override val typeName: String get() = "Script (${script.javaClass.simpleName})"

    override fun onAttach() {
        script.entity = entity ?: return
        script.onCreate()
    }
    override fun onDetach() { script.onDestroy() }
    override fun onEnable() { script.enabled = true; script.onEnable() }
    override fun onDisable() { script.enabled = false; script.onDisable() }

    override fun update(dt: Float) {
        if (!script.enabled) return
        if (!hasStarted) { hasStarted = true; script.onStart(); script.isStarted = true }
        script.onUpdate(dt)
        script.updateTimer(dt)
    }
    override fun fixedUpdate(dt: Float) { if (script.enabled) script.onFixedUpdate(dt) }
    override fun lateUpdate(dt: Float) { if (script.enabled) script.onLateUpdate(dt) }
}

/** Name -> factory registry so serialized scenes can rebuild behaviour. */
class ScriptRegistry {
    private val factories = LinkedHashMap<String, () -> GameScript>()
    private val descriptions = HashMap<String, String>()

    fun register(name: String, description: String = "", factory: () -> GameScript) {
        factories[name] = factory
        descriptions[name] = description
    }
    fun create(name: String): GameScript? = factories[name]?.invoke()
    fun has(name: String): Boolean = factories.containsKey(name)
    fun getNames(): List<String> = factories.keys.toList()
    fun getDescription(name: String): String = descriptions[name] ?: ""
    fun clear() { factories.clear(); descriptions.clear() }
    fun count(): Int = factories.size

    companion object {
        val builtIn: ScriptRegistry by lazy {
            ScriptRegistry().also { BuiltInScripts.registerAll(it) }
        }
    }
}

// =====================================================================
//  Built-in gameplay scripts (also available in the Maker script list)
// =====================================================================

object BuiltInScripts {
    /**
     * Built-in script catalog. Each script is registered under a short gameplay
     * name and under its Kotlin class name, so serialized scenes survive both
     * editor renames and class based lookups.
     */
    private fun ScriptRegistry.add(name: String, description: String, factory: () -> GameScript) {
        register(name, description, factory)
        runCatching { register(factory().javaClass.simpleName, description, factory) }
    }

    fun registerAll(registry: ScriptRegistry) {
        registry.add("PlatformerController", "Runs, jumps and applies gravity via Rigidbody2D", ::PlatformerControllerScript)
        registry.add("TopDownController", "8-way movement, ideal for top down games", ::TopDownControllerScript)
        registry.add("SideScrollerCamera", "Smoothly follows a target with a dead zone", ::CameraFollowScript)
        registry.add("HealthSystem", "Tracks HP, invulnerability frames and death", ::HealthScript)
        registry.add("EnemyPatrol", "Moves back and forth between two points", ::PatrolScript)
        registry.add("CoinPickup", "Spins and self destroys when collected", ::CoinScript)
        registry.add("MovingPlatform", "Moves along a list of waypoints", ::MovingPlatformScript)
        registry.add("EnemyChase", "Chases the closest object with a tag", ::EnemyAIScript)
        registry.add("Rotator", "Rotates the transform at a constant speed", ::RotatorScript)
        registry.add("Bobbing", "Sine wave vertical bob (floating items, UI icons)", ::BobScript)
        registry.add("DestroyAfterTime", "Auto-destroys after N seconds", ::DestroyAfterTimeScript)
        registry.add("Spawner", "Spawns prefab-like entities on an interval", ::SpawnerScript)
    }

}

class PlatformerControllerScript : GameScript() {
    var moveSpeed: Float = 6f
    var jumpForce: Float = 12f
    var coyoteTime: Float = 0.12f
    var jumpBuffer: Float = 0.12f
    var doubleJump: Boolean = false
    var canControlInAir: Boolean = true
    private var lastGroundedTime: Float = -99f
    private var jumpPressedTime: Float = -99f
    private var jumpsUsed: Int = 0
    var isGrounded: Boolean = false
    private var body: RigidBody2D? = null

    override fun onStart() { body = entity.getComponent() }

    override fun onUpdate(dt: Float) {
        val rb = body ?: return
        // The physics solver publishes contact state every step; trust it first
        // and let collision callbacks or a downward probe refine it.
        if (rb.isGrounded) isGrounded = true
        else probeGround(rb)
        val axis = Input.getAxis("Horizontal")
        if (isGrounded || canControlInAir) rb.velocity.x = axis * moveSpeed

        if (isGrounded) {
            lastGroundedTime = Time.time
            jumpsUsed = 0
        }

        if (Input.isKeyPressed(KeyCode.SPACE) || Input.isButtonPressed("Jump")) {
            jumpPressedTime = Time.time
        }

        val withinCoyote = (Time.time - lastGroundedTime) <= coyoteTime
        val buffered = (Time.time - jumpPressedTime) <= jumpBuffer
        if (buffered && (withinCoyote || (doubleJump && jumpsUsed < 2))) {
            rb.velocity.y = jumpForce
            jumpsUsed++
            jumpPressedTime = -99f
            lastGroundedTime = -99f
            isGrounded = false
            rb.isGrounded = false
        }

        // Variable jump height
        if (rb.velocity.y > 0f && !Input.isKeyDown(KeyCode.SPACE) && !Input.isDownButton("Jump")) {
            rb.velocity.y *= 0.86f
        }

        // Face movement direction
        val renderer = entity.getComponent<SpriteRenderer>()
        if (renderer != null && axis != 0f) renderer.flipX = axis < 0f
    }

    /**
     * Fallback ground check for gameplay logic running outside the physics
     * step (headless tests, editor preview). Casts a tiny ray downwards.
     */
    private fun probeGround(rb: RigidBody2D) {
        if (rb.velocity.y > 0.1f) { isGrounded = false; return }
        val sensorCorner = transform.position + Vec2(0f, -0.55f)
        val hit = Engine.physics?.raycast(sensorCorner, Vec2(0f, -1f), 0.12f)
        isGrounded = hit != null
    }

    override fun onCollisionEnter2D(other: Entity) {
        val myPos = transform.position
        val otherPos = other.getComponent<Transform>()?.position ?: return
        if (myPos.y > otherPos.y) { isGrounded = true; jumpsUsed = 0 }
    }
    override fun onCollisionStay2D(other: Entity) {
        val otherPos = other.getComponent<Transform>()?.position ?: return
        if (transform.position.y > otherPos.y) isGrounded = true
    }
    override fun onCollisionExit2D(other: Entity) {
        val otherPos = other.getComponent<Transform>()?.position ?: return
        if (transform.position.y > otherPos.y) isGrounded = false
    }
}

class TopDownControllerScript : GameScript() {
    var moveSpeed: Float = 5f
    var rotateToDirection: Boolean = true
    var useRigidbody: Boolean = false
    var acceleration: Float = 20f

    private var velocity: Vec2 = Vec2.ZERO

    override fun onUpdate(dt: Float) {
        val input = Vec2(Input.getAxis("Horizontal"), Input.getAxis("Vertical"))
        val target = input.normalized() * moveSpeed
        velocity = velocity.lerp(target, (acceleration * dt).coerceIn(0f, 1f))
        val body = entity.getComponent<RigidBody2D>()
        if (useRigidbody && body != null) body.velocity = velocity
        else transform.position = transform.position + velocity * dt
        if (rotateToDirection && !input.isZero()) {
            transform.lookAtSmooth(transform.position + input, 18f, dt)
        }
    }
}

class CameraFollowScript : GameScript() {
    var targetTag: String = "Player"
    var offset: Vec2 = Vec2(0f, 1f)
    var smoothTime: Float = 0.15f
    var lookAhead: Float = 1.5f
    var clampToBounds: Boolean = false
    var boundsMin: Vec2 = Vec2(-50f, -50f)
    var boundsMax: Vec2 = Vec2(50f, 50f)

    private var velocity: Vec2 = Vec2.ZERO

    override fun onLateUpdate(dt: Float) {
        val target = Engine.world?.findByTag(targetTag)?.firstOrNull() ?: return
        val targetPos = target.transform.position + target.transform.forward * 0f
        val desired = targetPos + offset
        transform.position = smoothDamp(transform.position, desired, smoothTime, dt)
        if (clampToBounds) {
            transform.position = transform.position.clamp(boundsMin, boundsMax)
        }
    }

    private fun smoothDamp(current: Vec2, target: Vec2, smoothTime: Float, dt: Float): Vec2 {
        val omega = 2f / smoothTime.coerceAtLeast(0.0001f)
        val x = omega * dt
        val exp = 1f / (1f + x + 0.48f * x * x + 0.235f * x * x * x)
        val change = current - target
        val temp = (velocity + change * omega) * dt
        velocity = (velocity - temp * omega) * exp
        return target + (change + temp) * exp
    }
}

class HealthScript : GameScript() {
    var maxHealth: Float = 100f
    var currentHealth: Float = 100f
    var invulnerabilityTime: Float = 0.6f
    var destroyOnDeath: Boolean = true
    var destroyDelay: Float = 0.5f
    var damageFlash: Boolean = true

    private var lastDamageTime: Float = -99f
    var onDeath: (() -> Unit)? = null
    var onDamaged: ((Float) -> Unit)? = null
    var onHealthChanged: ((Float) -> Unit)? = null

    val isDead: Boolean get() = currentHealth <= 0f
    val healthPercent: Float get() = (currentHealth / maxHealth).coerceIn(0f, 1f)

    override fun onStart() { currentHealth = maxHealth }

    fun takeDamage(amount: Float) {
        if (isDead) return
        if (Time.time - lastDamageTime < invulnerabilityTime) return
        lastDamageTime = Time.time
        currentHealth = (currentHealth - amount).coerceAtLeast(0f)
        onDamaged?.invoke(amount)
        onHealthChanged?.invoke(currentHealth)
        if (damageFlash) entity.getComponent<com.pix2d.engine.components.SpriteEffects>()?.flash()
        if (isDead) die()
    }

    fun heal(amount: Float) {
        currentHealth = (currentHealth + amount).coerceAtMost(maxHealth)
        onHealthChanged?.invoke(currentHealth)
    }

    fun die() {
        onDeath?.invoke()
        if (destroyOnDeath) {
            val target = entity
            if (destroyDelay <= 0f) target.destroy()
            else Engine.scheduleTimer(destroyDelay) { target.destroy() }
        }
    }

    override fun onCollisionEnter2D(other: Entity) {
        val damageSource = other.getComponent<DamageSource>()
        if (damageSource != null) takeDamage(damageSource.damage)
    }
}

/** Marker component other entities can use to damage a [HealthScript]. */
class DamageSource : Component() {
    var damage: Float = 10f
    var destroyOnHit: Boolean = false
}

class PatrolScript : GameScript() {
    var distance: Float = 4f
    var speed: Float = 2f
    var waitTime: Float = 0.6f
    private var direction: Float = 1f
    private var startPosition: Vec2? = null
    private var waitTimer: Float = 0f

    override fun onStart() { startPosition = transform.position.copyVec() }

    override fun onUpdate(dt: Float) {
        val origin = startPosition ?: return
        if (waitTimer > 0f) { waitTimer -= dt; return }
        transform.position.x = transform.position.x + direction * speed * dt
        if (transform.position.x > origin.x + distance) { transform.position.x = origin.x + distance; direction = -1f; waitTimer = waitTime }
        if (transform.position.x < origin.x - distance) { transform.position.x = origin.x - distance; direction = 1f; waitTimer = waitTime }
        entity.getComponent<SpriteRenderer>()?.flipX = direction < 0f
    }
}

class CoinScript : GameScript() {
    var value: Int = 1
    var spinSpeed: Float = 240f
    var bobAmplitude: Float = 0.15f
    var bobSpeed: Float = 3f
    private var startY: Float = 0f
    private var spin: Float = 0f

    override fun onStart() { startY = transform.position.y }

    override fun onUpdate(dt: Float) {
        spin += spinSpeed * dt
        transform.rotation = spin
        transform.position.y = startY + kotlin.math.sin(Time.time * bobSpeed) * bobAmplitude
    }

    override fun onTriggerEnter2D(other: Entity) {
        Engine.audio?.playSfx("coin_pickup", 0.8f, 1.1f)
        entity.destroy()
    }
}

class MovingPlatformScript : GameScript() {
    var waypoints: MutableList<Vec2> = mutableListOf()
    var speed: Float = 2f
    var pingPong: Boolean = true
    var waitTime: Float = 0.4f
    private var index: Int = 0
    private var direction: Int = 1
    private var waitTimer: Float = 0f
    private var startPosition: Vec2? = null

    override fun onStart() {
        startPosition = transform.position.copyVec()
        if (waypoints.isEmpty()) waypoints = mutableListOf(transform.position.copyVec(), transform.position + Vec2(4f, 0f))
    }

    override fun onUpdate(dt: Float) {
        if (waypoints.size < 2) return
        if (waitTimer > 0f) { waitTimer -= dt; return }
        val target = waypoints[index]
        val delta = target - transform.position
        val step = speed * dt
        if (delta.length() <= step) {
            transform.position = target.copyVec()
            waitTimer = waitTime
            if (pingPong) {
                index += direction
                if (index >= waypoints.size) { index = waypoints.size - 2; direction = -1 }
                if (index < 0) { index = 1; direction = 1 }
            } else {
                index = (index + 1) % waypoints.size
            }
        } else {
            transform.position = transform.position + delta.normalized() * step
        }
    }
}

class EnemyAIScript : GameScript() {
    var targetTag: String = "Player"
    var detectionRange: Float = 8f
    var attackRange: Float = 1.4f
    var moveSpeed: Float = 2.5f
    var damage: Float = 10f
    var attackCooldown: Float = 1f
    private var lastAttack: Float = -99f

    override fun onStart() {
        val damageSource = entity.getComponent<DamageSource>() ?: entity.addComponent<DamageSource>()
        damageSource.damage = damage
    }

    override fun onUpdate(dt: Float) {
        val player = Engine.world?.findByTag(targetTag)?.firstOrNull() ?: return
        val toPlayer = player.transform.position - transform.position
        val distance = toPlayer.length()
        if (distance > detectionRange) return
        if (distance > attackRange) {
            transform.position = transform.position + toPlayer.normalized() * moveSpeed * dt
            entity.getComponent<SpriteRenderer>()?.flipX = toPlayer.x < 0f
        } else if (Time.time - lastAttack >= attackCooldown) {
            lastAttack = Time.time
            for (component in player.getAllComponents()) {
                val held = (component as? ScriptHolder)?.script ?: continue
                if (held is HealthScript) {
                    held.takeDamage(damage)
                    break
                }
            }
        }
    }
}

class RotatorScript : GameScript() {
    var degreesPerSecond: Float = 90f
    override fun onUpdate(dt: Float) { transform.rotation += degreesPerSecond * dt }
}

class BobScript : GameScript() {
    var amplitude: Float = 0.2f
    var frequency: Float = 1.5f
    private var startPosition: Vec2? = null
    override fun onStart() { startPosition = transform.position.copyVec() }
    override fun onUpdate(dt: Float) {
        val start = startPosition ?: return
        transform.position.y = start.y + kotlin.math.sin(Time.time * frequency * MathUtils.TWO_PI) * amplitude
    }
}

class DestroyAfterTimeScript : GameScript() {
    var lifetime: Float = 2f
    override fun onStart() {
        val target = entity
        Engine.scheduleTimer(lifetime) { target.destroy() }
    }
}

class SpawnerScript : GameScript() {
    var interval: Float = 2f
    var maxSpawns: Int = 20
    var spawnRadius: Float = 3f
    var template: Entity? = null
    private var timer: Float = 0f
    private var spawned: Int = 0

    override fun onUpdate(dt: Float) {
        if (spawned >= maxSpawns) return
        timer += dt
        if (timer >= interval) {
            timer = 0f
            val source = template ?: return
            val scene = Engine.scene ?: return
            val copy = scene.world.instantiate(source)
            copy.transform.position = transform.position + MathUtils.randomPointInCircle(spawnRadius)
            spawned++
        }
    }
}
