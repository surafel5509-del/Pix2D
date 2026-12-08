package com.pix2d.engine.ecs

import com.pix2d.engine.components.Transform
import com.pix2d.engine.math.Vec2
import java.util.concurrent.atomic.AtomicInteger

/** Base class for every component. Components are scripts-less data + behaviour holders. */
abstract class Component {
    var entity: Entity? = null
        internal set
    var enabled: Boolean = true
    open fun onAttach() {}
    open fun onDetach() {}
    open fun onEnable() {}
    open fun onDisable() {}
    open fun update(dt: Float) {}
    open fun fixedUpdate(dt: Float) {}
    open fun lateUpdate(dt: Float) {}
    /** Editor display name. */
    open val typeName: String get() = javaClass.simpleName
}

/** Lightweight opaque handle used by scripts and the editor. */
class Entity(val id: Int, var name: String = "Entity_$id") {
    private val components = LinkedHashMap<Class<out Component>, Component>()
    var isActive: Boolean = true
    var tag: String = "Untagged"
    var layer: Int = 0
    var parent: Entity? = null
    val children: MutableList<Entity> = mutableListOf()

    /** World that owns this entity, used for frame-deferred destruction. */
    var world: World? = null
        internal set

    /**
     * Queues this entity for destruction at the end of the current frame.
     * Safe to call from component/script update loops (unlike immediate removal).
     */
    fun destroy() {
        val owner = world
        if (owner != null) owner.destroyEntity(this) else EntityManager.destroy(this)
    }

    /** Stable unique id of the transform this entity owns (created on demand). */
    val transform: Transform get() = getComponent() ?: addComponent()

    fun <T : Component> addComponent(component: T): T {
        component.entity = this
        components[component.javaClass] = component
        component.onAttach()
        if (component.enabled) component.onEnable()
        return component
    }

    inline fun <reified T : Component> addComponent(): T = addComponent(newInstance(T::class.java))

    fun <T : Component> getComponent(type: Class<T>): T? {
        @Suppress("UNCHECKED_CAST")
        return components[type] as? T
    }

    inline fun <reified T : Component> getComponent(): T? = getComponent(T::class.java)

    fun <T : Component> hasComponent(type: Class<T>): Boolean = components.containsKey(type)
    inline fun <reified T : Component> hasComponent(): Boolean = hasComponent(T::class.java)

    fun <T : Component> removeComponent(type: Class<T>) {
        val c = components.remove(type)
        c?.onDisable()
        c?.onDetach()
        c?.entity = null
    }

    inline fun <reified T : Component> removeComponent(): Boolean {
        if (!hasComponent<T>()) return false
        removeComponent(T::class.java)
        return true
    }

    fun getAllComponents(): List<Component> = components.values.toList()

    fun addChild(child: Entity) {
        if (child === this) return
        child.parent?.removeChild(child)
        child.parent = this
        children.add(child)
    }

    fun removeChild(child: Entity) {
        child.parent = null
        children.remove(child)
    }

    fun findChild(childName: String): Entity? =
        children.firstOrNull { it.name == childName } ?: children.firstNotNullOfOrNull { it.findChild(childName) }

    fun findChildren(childName: String): List<Entity> = children.filter { it.name == childName }

    fun getWorldPosition(): Vec2 {
        var pos = getComponent<Transform>()?.position ?: Vec2.ZERO
        var p = parent
        while (p != null) {
            val pp = p.getComponent<Transform>()?.position ?: Vec2.ZERO
            pos = pos + pp
            p = p.parent
        }
        return pos
    }

    fun isActiveInHierarchy(): Boolean {
        var e: Entity? = this
        while (e != null) {
            if (!e.isActive) return false
            e = e.parent
        }
        return true
    }

    override fun toString(): String = "Entity(id=$id, name=$name)"

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun <T : Component> newInstance(type: Class<T>): T =
            try {
                val ctor = type.getDeclaredConstructor()
                ctor.isAccessible = true
                ctor.newInstance() as T
            } catch (e: Exception) {
                throw IllegalStateException(
                    "Component ${type.name} needs a public no-arg constructor", e
                )
            }
    }
}

object EntityManager {
    private val counter = AtomicInteger(1)
    private val registry = LinkedHashMap<Int, Entity>()

    fun create(name: String = "GameObject"): Entity {
        val e = Entity(counter.getAndIncrement(), name)
        registry[e.id] = e
        return e
    }

    fun register(entity: Entity) { registry[entity.id] = entity }

    fun destroy(entity: Entity) {
        entity.getAllComponents().forEach { it.onDisable(); it.onDetach() }
        entity.children.toList().forEach { destroy(it) }
        entity.parent?.removeChild(entity)
        registry.remove(entity.id)
    }

    fun findById(id: Int): Entity? = registry[id]
    fun findByName(name: String): Entity? = registry.values.firstOrNull { it.name == name }
    fun findByTag(tag: String): List<Entity> = registry.values.filter { it.tag == tag }
    fun all(): List<Entity> = registry.values.toList()
    fun clear() { registry.clear(); counter.set(1) }
    fun count(): Int = registry.size
}

/** A system processes a subset of entities every frame. */
abstract class System(val order: Int = 0) {
    open fun onStart(world: World) {}
    open fun update(world: World, dt: Float) {}
    open fun fixedUpdate(world: World, dt: Float) {}
    open fun lateUpdate(world: World, dt: Float) {}
    open fun render(world: World) {}
    open fun onDestroy() {}
}

class World(var sceneName: String = "Untitled") {
    val entities: MutableList<Entity> = mutableListOf()
    val systems: MutableList<System> = mutableListOf()
    var gravity: Vec2 = Vec2(0f, -9.81f)
    private val pendingRemoval = mutableListOf<Entity>()

    fun addEntity(e: Entity) {
        if (!entities.contains(e)) {
            e.world = this
            entities.add(e)
            EntityManager.register(e)
        }
    }

    fun createEntity(name: String): Entity {
        val e = EntityManager.create(name)
        // Every entity owns a Transform from birth, like a Unity GameObject,
        // so position/rotation reads never race with lazily added components.
        if (!e.hasComponent<Transform>()) e.addComponent<Transform>()
        addEntity(e)
        return e
    }

    fun instantiate(original: Entity): Entity {
        val copy = EntityManager.create(original.name)
        copy.tag = original.tag
        copy.layer = original.layer
        copy.isActive = original.isActive
        copy.addComponent<Transform>().apply {
            position = original.transform.position.copyVec()
            rotation = original.transform.rotation
            scale = original.transform.scale.copyVec()
        }
        for (c in original.getAllComponents()) {
            if (c is Transform) continue
            try {
                @Suppress("UNCHECKED_CAST")
                val componentClass = c.javaClass as Class<Component>
                copy.addComponent(Entity.newInstance(componentClass))
            } catch (e: Exception) { /* component not cloneable, skip */ }
        }
        addEntity(copy)
        return copy
    }

    fun destroyEntity(e: Entity) { if (!pendingRemoval.contains(e)) pendingRemoval.add(e) }
    fun destroyImmediate(e: Entity) {
        e.children.toList().forEach { destroyImmediate(it) }
        entities.remove(e)
        e.world = null
        EntityManager.destroy(e)
    }

    fun flushDestruction() {
        if (pendingRemoval.isEmpty()) return
        val batch = pendingRemoval.toList()
        pendingRemoval.clear()
        for (entity in batch) {
            // A destroyed parent may already have taken the children with it.
            if (entities.contains(entity)) destroyImmediate(entity)
        }
    }

    fun addSystem(s: System) { systems.add(s); systems.sortBy { it.order }; s.onStart(this) }
    fun removeSystem(s: System) { systems.remove(s); s.onDestroy() }

    // Every loop below snapshots the entity list: components and systems are
    // allowed to spawn or destroy entities mid-frame (spawners, bullets, deaths),
    // which would otherwise mutate the list being iterated.
    fun update(dt: Float) {
        for (e in entities.toList()) {
            if (!e.isActiveInHierarchy()) continue
            for (c in e.getAllComponents()) if (c.enabled) c.update(dt)
        }
        for (s in systems.toList()) s.update(this, dt)
        flushDestruction()
    }

    fun fixedUpdate(dt: Float) {
        for (e in entities.toList()) {
            if (!e.isActiveInHierarchy()) continue
            for (c in e.getAllComponents()) if (c.enabled) c.fixedUpdate(dt)
        }
        for (s in systems.toList()) s.fixedUpdate(this, dt)
    }

    fun lateUpdate(dt: Float) {
        for (e in entities.toList()) {
            if (!e.isActiveInHierarchy()) continue
            for (c in e.getAllComponents()) if (c.enabled) c.lateUpdate(dt)
        }
        for (s in systems.toList()) s.lateUpdate(this, dt)
    }

    fun <T : Component> query(type: Class<T>): List<Entity> = entities.filter { it.hasComponent(type) }
    inline fun <reified T : Component> query(): List<Entity> = query(T::class.java)
    fun <T : Component> queryEnabled(type: Class<T>): List<Entity> =
        entities.filter { e ->
            val c = e.getComponent(type)
            e.isActiveInHierarchy() && c != null && c.enabled
        }

    fun find(name: String): Entity? = entities.firstOrNull { it.name == name }
    fun findByTag(tag: String): List<Entity> = entities.filter { it.tag == tag }
    fun clear() { entities.clear(); systems.clear(); pendingRemoval.clear() }
    fun entityCount(): Int = entities.size
}
