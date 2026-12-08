package com.pix2d.editor.undo

import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.math.Vec2
import com.pix2d.engine.scene.Scene

/** One reversible edit made in the Maker. */
interface EditorCommand {
    val label: String
    fun execute()
    fun undo()
    val isMergeable: Boolean get() = false
    fun mergeWith(other: EditorCommand): Boolean = false
}

/**
 * Undo stack with merge support, so dragging a gizmo produces one undo entry
 * instead of hundreds.
 */
class UndoManager(private val limit: Int = 100) {
    private val undoStack = ArrayDeque<EditorCommand>()
    private val redoStack = ArrayDeque<EditorCommand>()
    var onChanged: (() -> Unit)? = null
    var isPerforming: Boolean = false
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoLabel: String get() = undoStack.lastOrNull()?.label ?: ""
    val redoLabel: String get() = redoStack.lastOrNull()?.label ?: ""

    fun execute(command: EditorCommand) {
        if (isPerforming) return
        isPerforming = true
        command.execute()
        val previous = undoStack.lastOrNull()
        if (previous != null && command.isMergeable && previous.isMergeable && previous.mergeWith(command)) {
            redoStack.clear()
        } else {
            undoStack.addLast(command)
            redoStack.clear()
            trim()
        }
        isPerforming = false
        onChanged?.invoke()
    }

    /** Registers an already applied change (e.g. a completed drag). */
    fun push(command: EditorCommand) {
        undoStack.addLast(command)
        redoStack.clear()
        trim()
        onChanged?.invoke()
    }

    fun undo(): String? {
        val command = undoStack.removeLastOrNull() ?: return null
        isPerforming = true
        command.undo()
        isPerforming = false
        redoStack.addLast(command)
        onChanged?.invoke()
        return command.label
    }

    fun redo(): String? {
        val command = redoStack.removeLastOrNull() ?: return null
        isPerforming = true
        command.execute()
        isPerforming = false
        undoStack.addLast(command)
        onChanged?.invoke()
        return command.label
    }

    fun clear() { undoStack.clear(); redoStack.clear(); onChanged?.invoke() }
    fun undoCount(): Int = undoStack.size
    fun redoCount(): Int = redoStack.size

    private fun trim() {
        while (undoStack.size > limit) undoStack.removeFirst()
    }
}

class TransformCommand(
    private val entity: Entity,
    private val oldPosition: Vec2,
    private val newPosition: Vec2,
    private val oldRotation: Float,
    private val newRotation: Float,
    private val oldScale: Vec2,
    private val newScale: Vec2
) : EditorCommand {
    override val label: String = "Transform ${entity.name}"

    override fun execute() = apply(newPosition, newRotation, newScale)
    override fun undo() = apply(oldPosition, oldRotation, oldScale)

    private fun apply(position: Vec2, rotation: Float, scale: Vec2) {
        val transform = entity.getComponent<com.pix2d.engine.components.Transform>() ?: return
        transform.position = position.copyVec()
        transform.rotation = rotation
        transform.scale = scale.copyVec()
    }
}

/** Deferred transform command that only keeps the start snapshot until commit. */
class DragTransformCommand(
    private val entity: Entity,
    private val oldPosition: Vec2,
    private val oldRotation: Float,
    private val oldScale: Vec2
) : EditorCommand {
    override val label: String = "Move ${entity.name}"
    private var newPosition: Vec2 = oldPosition.copyVec()
    private var newRotation: Float = oldRotation
    private var newScale: Vec2 = oldScale.copyVec()
    private var captured = false

    fun captureCurrent() {
        val transform = entity.getComponent<com.pix2d.engine.components.Transform>() ?: return
        newPosition = transform.position.copyVec()
        newRotation = transform.rotation
        newScale = transform.scale.copyVec()
        captured = true
    }

    val hasChanged: Boolean
        get() = captured && (oldPosition.distance(newPosition) > 0.0001f ||
            kotlin.math.abs(oldRotation - newRotation) > 0.0001f ||
            oldScale.distance(newScale) > 0.0001f)

    override fun execute() { apply(newPosition, newRotation, newScale) }
    override fun undo() { apply(oldPosition, oldRotation, oldScale) }

    private fun apply(position: Vec2, rotation: Float, scale: Vec2) {
        val transform = entity.getComponent<com.pix2d.engine.components.Transform>() ?: return
        transform.position = position.copyVec()
        transform.rotation = rotation
        transform.scale = scale.copyVec()
    }
}

class CreateEntityCommand(
    private val scene: Scene,
    private val entity: Entity,
    private val onSelect: (Entity?) -> Unit = {}
) : EditorCommand {
    override val label: String = "Create ${entity.name}"
    private var parentId: Int = entity.parent?.id ?: -1

    override fun execute() {
        if (!scene.world.entities.contains(entity)) {
            if (parentId > 0) {
                val parent = scene.world.entities.firstOrNull { it.id == parentId }
                parent?.addChild(entity)
            }
            scene.world.addEntity(entity)
        }
        onSelect(entity)
    }

    override fun undo() {
        scene.world.entities.remove(entity)
        scene.world.destroyImmediate(entity)
        onSelect(null)
    }
}

class DeleteEntityCommand(
    private val scene: Scene,
    private val entity: Entity
) : EditorCommand {
    override val label: String = "Delete ${entity.name}"

    override fun execute() {
        scene.world.destroyImmediate(entity)
    }

    override fun undo() {
        scene.world.addEntity(entity)
    }
}

class RenameEntityCommand(
    private val entity: Entity,
    private val oldName: String,
    private val newName: String
) : EditorCommand {
    override val label: String = "Rename to $newName"
    override fun execute() { entity.name = newName }
    override fun undo() { entity.name = oldName }
}

class PropertyCommand(
    private val label0: String,
    private val setter: (String) -> Unit,
    private val oldValue: String,
    private val newValue: String
) : EditorCommand {
    override val label: String = label0
    override fun execute() = setter(newValue)
    override fun undo() = setter(oldValue)
}

class ComponentCommand(
    private val scene: Scene,
    private val label0: String,
    private val add: () -> Unit,
    private val remove: () -> Unit
) : EditorCommand {
    override val label: String = label0
    override fun execute() = add()
    override fun undo() = remove()
}

class CompoundCommand(
    private val label0: String,
    private val commands: List<EditorCommand>
) : EditorCommand {
    override val label: String = label0
    override fun execute() = commands.forEach { it.execute() }
    override fun undo() = commands.reversed().forEach { it.undo() }
}

class SceneSnapshotCommand(
    private val label0: String,
    private val applyBefore: () -> Unit,
    private val applyAfter: () -> Unit
) : EditorCommand {
    override val label: String = label0
    override fun execute() = applyAfter()
    override fun undo() = applyBefore()
}
