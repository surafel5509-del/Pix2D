package com.pix2d.engine.physics

import com.pix2d.engine.components.BoxCollider2D
import com.pix2d.engine.components.CircleCollider2D
import com.pix2d.engine.components.Collider2D
import com.pix2d.engine.components.PolygonCollider2D
import com.pix2d.engine.components.RigidBody2D
import com.pix2d.engine.components.Transform
import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.ecs.World
import com.pix2d.engine.math.MathUtils
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2

data class RaycastHit(
    val entity: Entity,
    val point: Vec2,
    val normal: Vec2,
    val distance: Float,
    val collider: Collider2D? = null
)

data class CollisionInfo(
    val entityA: Entity,
    val entityB: Entity,
    val normal: Vec2,
    val penetration: Float,
    val isTrigger: Boolean,
    val contactPoint: Vec2 = Vec2.ZERO
)

/**
 * Lightweight 2D physics world: gravity integration, AABB + circle narrow phase,
 * iterative penetration resolution, triggers, raycasts and overlap queries.
 * The engine runs it on the fixed timestep.
 */
class PhysicsWorld(private val world: World) {
    var gravity: Vec2 = Vec2(0f, -9.81f)
    var velocityIterations: Int = 6
    var positionIterations: Int = 3
    var enabled: Boolean = true
    var fixedDelta: Float = 1f / 60f

    private val collisionCallbacks = mutableListOf<(CollisionInfo) -> Unit>()
    private val triggerCallbacks = mutableListOf<(CollisionInfo) -> Unit>()
    private val contactPairs = HashSet<Long>()
    private val previousPairs = HashSet<Long>()
    private val collisionEnterCallbacks = mutableListOf<(CollisionInfo) -> Unit>()
    private val collisionExitCallbacks = mutableListOf<(CollisionInfo) -> Unit>()
    private val triggerEnterCallbacks = mutableListOf<(CollisionInfo) -> Unit>()
    private val triggerExitCallbacks = mutableListOf<(CollisionInfo) -> Unit>()

    var lastStepCollisionCount: Int = 0
        private set
    var lastStepTriggerCount: Int = 0
        private set

    fun onCollision(callback: (CollisionInfo) -> Unit) { collisionCallbacks.add(callback) }
    fun onTrigger(callback: (CollisionInfo) -> Unit) { triggerCallbacks.add(callback) }
    fun onCollisionEnter(callback: (CollisionInfo) -> Unit) { collisionEnterCallbacks.add(callback) }
    fun onCollisionExit(callback: (CollisionInfo) -> Unit) { collisionExitCallbacks.add(callback) }
    fun onTriggerEnter(callback: (CollisionInfo) -> Unit) { triggerEnterCallbacks.add(callback) }
    fun onTriggerExit(callback: (CollisionInfo) -> Unit) { triggerExitCallbacks.add(callback) }

    fun step(dt: Float) {
        if (!enabled) return
        fixedDelta = dt
        integrateBodies(dt)
        val colliders = collectColliders()
        previousPairs.clear()
        previousPairs.addAll(contactPairs)
        contactPairs.clear()
        lastStepCollisionCount = 0
        lastStepTriggerCount = 0

        for (i in colliders.indices) {
            for (j in i + 1 until colliders.size) {
                val a = colliders[i]
                val b = colliders[j]
                solvePair(a, b)
            }
        }

        // Contacts have been resolved, so anything that was still accelerating
        // downward (or upward) into a surface is now resting on it. Recording
        // that here keeps grounded state correct for the next frame instead of
        // letting gravity re-accelerate a body that is already supported.
        updateGroundedState()

        // Exit events
        for (pair in previousPairs) {
            if (contactPairs.contains(pair)) continue
            val idA = (pair shr 32).toInt()
            val idB = (pair and 0xFFFFFFFFL).toInt()
            val ea = world.entities.firstOrNull { it.id == idA } ?: continue
            val eb = world.entities.firstOrNull { it.id == idB } ?: continue
            val ca = getCollider(ea); val cb = getCollider(eb)
            val isTrigger = (ca?.isTrigger == true) || (cb?.isTrigger == true)
            val info = CollisionInfo(ea, eb, Vec2.ZERO, 0f, isTrigger)
            if (isTrigger) triggerExitCallbacks.forEach { it(info) } else collisionExitCallbacks.forEach { it(info) }
        }
        world.flushDestruction()
    }

    private fun integrateBodies(dt: Float) {
        for (entity in world.entities.toList()) {
            if (!entity.isActiveInHierarchy()) continue
            val body = entity.getComponent<RigidBody2D>() ?: continue
            if (!body.enabled || !body.isDynamic) continue
            val transform = entity.getComponent<Transform>() ?: continue
            if (body.useGravity) body.velocity = body.velocity + gravity * body.gravityScale * dt
            if (body.linearDrag > 0f) {
                val damp = (1f - body.linearDrag * dt).coerceIn(0f, 1f)
                body.velocity *= damp
            }
            if (!body.freezePositionX) transform.position.x = transform.position.x + body.velocity.x * dt
            if (!body.freezePositionY) transform.position.y = transform.position.y + body.velocity.y * dt
            if (!body.freezeRotation) {
                transform.rotation += body.angularVelocity * dt
                body.angularVelocity *= (1f - body.angularDrag * dt).coerceIn(0f, 1f)
            }
        }
    }

    /**
     * Marks dynamic bodies as grounded when another collider sits directly
     * beneath them. The engine, scripts and the Maker can all read this.
     */
    private fun updateGroundedState() {
        for (entity in world.entities.toList()) {
            if (!entity.isActiveInHierarchy()) continue
            val body = entity.getComponent<RigidBody2D>() ?: continue
            if (!body.enabled || !body.isDynamic) continue
            body.isGrounded = false
        }
        val colliders = collectColliders()
        for (i in colliders.indices) {
            val a = colliders[i]
            val body = a.entity.getComponent<RigidBody2D>() ?: continue
            if (!body.enabled || !body.isDynamic) continue
            val boundsA = a.collider.getBounds(a.transform)
            for (j in colliders.indices) {
                if (i == j) continue
                val b = colliders[j]
                if (b.collider.isTrigger) continue
                val boundsB = b.collider.getBounds(b.transform)
                val overlapX = minOf(boundsA.right, boundsB.right) - maxOf(boundsA.left, boundsB.left)
                if (overlapX <= 0.01f) continue
                val gap = boundsA.bottom - boundsB.top
                // Tolerance scales with the body so fast fallers are not missed.
                val tolerance = 0.02f + kotlin.math.abs(body.velocity.y) * fixedDelta
                if (gap in -0.01f..tolerance) {
                    body.isGrounded = true
                    break
                }
            }
        }
    }

    private data class ColliderEntry(val entity: Entity, val collider: Collider2D, val transform: Transform)

    private fun collectColliders(): List<ColliderEntry> {
        val list = ArrayList<ColliderEntry>(world.entities.size)
        for (e in world.entities.toList()) {
            if (!e.isActiveInHierarchy()) continue
            val c = getCollider(e) ?: continue
            if (!c.enabled) continue
            val t = e.getComponent<Transform>() ?: continue
            list.add(ColliderEntry(e, c, t))
        }
        return list
    }

    fun getCollider(entity: Entity): Collider2D? =
        entity.getComponent<BoxCollider2D>()
            ?: entity.getComponent<CircleCollider2D>()
            ?: entity.getComponent<PolygonCollider2D>()

    private fun pairKey(a: Int, b: Int): Long =
        if (a < b) (a.toLong() shl 32) or (b.toLong() and 0xFFFFFFFFL)
        else (b.toLong() shl 32) or (a.toLong() and 0xFFFFFFFFL)

    private fun solvePair(a: ColliderEntry, b: ColliderEntry) {
        if (a.entity === b.entity) return
        if ((a.collider.layerMask and b.collider.layerMask) == 0) return
        val boundsA = a.collider.getBounds(a.transform)
        val boundsB = b.collider.getBounds(b.transform)
        if (!boundsA.intersects(boundsB)) return

        val bodyA = a.entity.getComponent<RigidBody2D>()
        val bodyB = b.entity.getComponent<RigidBody2D>()
        if (bodyA?.isDynamic != true && bodyB?.isDynamic != true && !a.collider.isTrigger && !b.collider.isTrigger) return

        val overlap = computeOverlap(a, b, boundsA, boundsB) ?: return
        val isTrigger = a.collider.isTrigger || b.collider.isTrigger

        // Box-vs-box payloads report a collision even when they merely touch
        // (zero thickness). Only a real overlap may be pushed apart; treating a
        // resting contact as penetration makes a body hop forever.
        val boxVsBox = a.collider is BoxCollider2D && b.collider is BoxCollider2D
        val tinyY = 0.0005f
        val touchingOnly = boxVsBox &&
            (kotlin.math.abs(boundsA.bottom - boundsB.top) <= tinyY ||
                kotlin.math.abs(boundsA.top - boundsB.bottom) <= tinyY ||
                kotlin.math.abs(boundsA.left - boundsB.right) <= tinyY ||
                kotlin.math.abs(boundsA.right - boundsB.left) <= tinyY)
        val key = pairKey(a.entity.id, b.entity.id)
        val info = CollisionInfo(a.entity, b.entity, overlap.normal, overlap.penetration, isTrigger,
            Vec2((boundsA.center.x + boundsB.center.x) * 0.5f, (boundsA.center.y + boundsB.center.y) * 0.5f))

        contactPairs.add(key)
        val isNew = !previousPairs.contains(key)

        if (isTrigger) {
            lastStepTriggerCount++
            triggerCallbacks.forEach { it(info) }
            if (isNew) {
                triggerEnterCallbacks.forEach { it(info) }
                notifyTriggerScripts(a.entity, b.entity)
                notifyTriggerScripts(b.entity, a.entity)
            }
            return
        }

        lastStepCollisionCount++
        if (!touchingOnly) collisionCallbacks.forEach { it(info) }
        if (isNew) {
            collisionEnterCallbacks.forEach { it(info) }
            notifyCollisionScripts(a.entity, b.entity)
            notifyCollisionScripts(b.entity, a.entity)
        }
        if (!touchingOnly) resolve(a, b, overlap, bodyA, bodyB)
    }

    private data class Overlap(val normal: Vec2, val penetration: Float)

    private fun computeOverlap(a: ColliderEntry, b: ColliderEntry, boundsA: Rect, boundsB: Rect): Overlap? {
        val overlapX = (minOf(boundsA.right, boundsB.right) - maxOf(boundsA.left, boundsB.left))
        val overlapY = (minOf(boundsA.top, boundsB.top) - maxOf(boundsA.bottom, boundsB.bottom))
        if (overlapX <= 0f || overlapY <= 0f) return null
        return if (overlapX < overlapY) {
            val dir = if (boundsA.center.x < boundsB.center.x) -1f else 1f
            Overlap(Vec2(dir, 0f), overlapX)
        } else {
            val dir = if (boundsA.center.y < boundsB.center.y) -1f else 1f
            Overlap(Vec2(0f, dir), overlapY)
        }
    }

    private fun resolve(a: ColliderEntry, b: ColliderEntry, overlap: Overlap, bodyA: RigidBody2D?, bodyB: RigidBody2D?) {
        // Bind the active bodies to local non-null values: Kotlin does not smart
        // cast through a stored Boolean, and this keeps the solver identical
        // across compiler versions.
        val activeA = bodyA?.takeIf { it.isDynamic }
        val activeB = bodyB?.takeIf { it.isDynamic }
        if (activeA == null && activeB == null) return

        val totalMass = (activeA?.mass ?: 0f) + (activeB?.mass ?: 0f)
        if (totalMass <= 0f) return
        val ratioA = if (activeA != null) (activeB?.mass ?: totalMass) / totalMass else 0f
        val ratioB = if (activeB != null) (activeA?.mass ?: totalMass) / totalMass else 0f
        // When the other body is static the moving body absorbs the whole push.
        val ra = if (activeB != null) ratioA else 1f
        val rb = if (activeA != null) ratioB else 1f

        val moveA = overlap.normal * (overlap.penetration * ra)
        val moveB = overlap.normal * (-overlap.penetration * rb)
        if (activeA != null) a.transform.position = a.transform.position + moveA
        if (activeB != null) b.transform.position = b.transform.position + moveB

        // Kill velocity along the collision normal (with restitution).
        if (activeA != null) {
            val vn = activeA.velocity.dot(overlap.normal)
            if (vn < 0f) {
                val bounce = activeA.bounciness.coerceIn(0f, 1f)
                activeA.velocity -= overlap.normal * (vn * (1f + bounce))
            }
            if (kotlin.math.abs(overlap.normal.x) > 0.5f) {
                activeA.velocity.x *= 1f - activeA.friction.coerceIn(0f, 1f) * 0.1f
            }
        }
        if (activeB != null) {
            val vn = activeB.velocity.dot(overlap.normal)
            if (vn > 0f) {
                val bounce = activeB.bounciness.coerceIn(0f, 1f)
                activeB.velocity -= overlap.normal * (vn * (1f + bounce))
            }
        }
    }

    private fun notifyCollisionScripts(target: Entity, other: Entity) {
        val holder = target.getComponent<com.pix2d.engine.scripting.ScriptHolder>()
        holder?.script?.onCollisionEnter2D(other)
    }

    private fun notifyTriggerScripts(target: Entity, other: Entity) {
        val holder = target.getComponent<com.pix2d.engine.scripting.ScriptHolder>()
        holder?.script?.onTriggerEnter2D(other)
    }

    // ---------------------------------------------------------------- queries

    fun raycast(origin: Vec2, direction: Vec2, maxDistance: Float, layerMask: Int = -1): RaycastHit? {
        val dir = direction.normalized()
        var closest: RaycastHit? = null
        var closestDistance = maxDistance
        for (e in world.entities) {
            if (!e.isActiveInHierarchy()) continue
            val collider = getCollider(e) ?: continue
            if (!collider.enabled || (collider.layerMask and layerMask) == 0) continue
            val t = e.getComponent<Transform>() ?: continue
            val bounds = collider.getBounds(t)
            val hit = raycastRect(origin, dir, bounds, closestDistance) ?: continue
            if (hit.second < closestDistance) {
                closestDistance = hit.second
                closest = RaycastHit(e, origin + dir * hit.second, hit.first, hit.second, collider)
            }
        }
        return closest
    }

    fun raycastAll(origin: Vec2, direction: Vec2, maxDistance: Float, layerMask: Int = -1): List<RaycastHit> {
        val dir = direction.normalized()
        val hits = mutableListOf<RaycastHit>()
        for (e in world.entities) {
            if (!e.isActiveInHierarchy()) continue
            val collider = getCollider(e) ?: continue
            if ((collider.layerMask and layerMask) == 0) continue
            val t = e.getComponent<Transform>() ?: continue
            val hit = raycastRect(origin, dir, collider.getBounds(t), maxDistance) ?: continue
            hits.add(RaycastHit(e, origin + dir * hit.second, hit.first, hit.second, collider))
        }
        return hits.sortedBy { it.distance }
    }

    /** Returns (normal, distance) or null. */
    private fun raycastRect(origin: Vec2, dir: Vec2, rect: Rect, maxDistance: Float): Pair<Vec2, Float>? {
        val invX = if (dir.x != 0f) 1f / dir.x else 1e30f
        val invY = if (dir.y != 0f) 1f / dir.y else 1e30f
        val tx1 = (rect.left - origin.x) * invX
        val tx2 = (rect.right - origin.x) * invX
        val ty1 = (rect.bottom - origin.y) * invY
        val ty2 = (rect.top - origin.y) * invY
        val tMin = maxOf(minOf(tx1, tx2), minOf(ty1, ty2))
        val tMax = minOf(maxOf(tx1, tx2), maxOf(ty1, ty2))
        if (tMax < 0f || tMin > tMax || tMin > maxDistance || tMin < 0f) return null
        val normal = when {
            tMin == minOf(tx1, tx2) -> Vec2(if (invX > 0f) -1f else 1f, 0f)
            else -> Vec2(0f, if (invY > 0f) -1f else 1f)
        }
        return Pair(normal, tMin)
    }

    fun overlapCircle(center: Vec2, radius: Float, layerMask: Int = -1): List<Entity> {
        val rect = Rect(center.x - radius, center.y - radius, radius * 2f, radius * 2f)
        return world.entities.filter { e ->
            if (!e.isActiveInHierarchy()) return@filter false
            val c = getCollider(e) ?: return@filter false
            if ((c.layerMask and layerMask) == 0) return@filter false
            val t = e.getComponent<Transform>() ?: return@filter false
            MathUtils.circleIntersectsRect(center, radius, c.getBounds(t))
        }
    }

    fun overlapBox(center: Vec2, size: Vec2, layerMask: Int = -1): List<Entity> {
        val rect = Rect.fromCenter(center, size)
        return world.entities.filter { e ->
            if (!e.isActiveInHierarchy()) return@filter false
            val c = getCollider(e) ?: return@filter false
            if ((c.layerMask and layerMask) == 0) return@filter false
            val t = e.getComponent<Transform>() ?: return@filter false
            c.getBounds(t).intersects(rect)
        }
    }

    fun overlapPoint(point: Vec2): Entity? = world.entities.firstOrNull { e ->
        val c = getCollider(e) ?: return@firstOrNull false
        val t = e.getComponent<Transform>() ?: return@firstOrNull false
        c.containsPoint(point, t)
    }

    fun getCollisionsFor(entity: Entity): List<Entity> =
        contactPairs.filter { (it shr 32).toInt() == entity.id || (it and 0xFFFFFFFFL).toInt() == entity.id }
            .mapNotNull { pair ->
                val otherId = if ((pair shr 32).toInt() == entity.id) (pair and 0xFFFFFFFFL).toInt() else (pair shr 32).toInt()
                world.entities.firstOrNull { it.id == otherId }
            }

    fun clearCallbacks() {
        collisionCallbacks.clear(); triggerCallbacks.clear()
        collisionEnterCallbacks.clear(); collisionExitCallbacks.clear()
        triggerEnterCallbacks.clear(); triggerExitCallbacks.clear()
    }
}
