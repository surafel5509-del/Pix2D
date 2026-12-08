package com.pix2d.editor.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.pix2d.engine.components.Animator
import com.pix2d.engine.components.AudioSource
import com.pix2d.engine.components.BoxCollider2D
import com.pix2d.engine.components.CameraComponent
import com.pix2d.engine.components.Canvas
import com.pix2d.engine.components.CircleCollider2D
import com.pix2d.engine.components.Light2D
import com.pix2d.engine.components.ParticleSystem
import com.pix2d.engine.components.PolygonCollider2D
import com.pix2d.engine.components.RectTransform
import com.pix2d.engine.components.RigidBody2D
import com.pix2d.engine.components.ShapeRenderer
import com.pix2d.engine.components.Sprite
import com.pix2d.engine.components.SpriteRenderer
import com.pix2d.engine.components.Tilemap
import com.pix2d.engine.components.Transform
import com.pix2d.engine.components.TriggerArea
import com.pix2d.engine.components.WorldText
import com.pix2d.engine.ecs.Component
import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.Vec2
import com.pix2d.engine.scene.Scene
import com.pix2d.engine.components.ScriptComponent
import com.pix2d.engine.scripting.DamageSource
import com.pix2d.engine.scripting.ScriptHolder
import com.pix2d.engine.scripting.ScriptRegistry

/**
 * The Maker inspector. Builds a full property editor for the selected entity:
 * identity, transform, every attached component with type specific controls,
 * plus add-component and asset assignment flows.
 */
class InspectorPanel(context: Context) : LinearLayout(context) {

    var scene: Scene? = null
    var selectedEntityId: Int = -1
    var onChanged: (() -> Unit)? = null
    var onEntitiesChanged: (() -> Unit)? = null
    var onStatus: ((String) -> Unit)? = null
    var onRequestSpritePicker: ((String) -> Unit)? = null
    var onRequestAudioPicker: ((String) -> Unit)? = null
    var onRequestColorPicker: ((Color, (Color) -> Unit) -> Unit)? = null
    var onComponentAdded: ((Entity, String) -> Unit)? = null
    var onComponentRemoved: ((Entity, String) -> Unit)? = null
    var onEntityRenamed: ((Entity, String) -> Unit)? = null

    private val content = LinearLayout(context)
    private val scrollView: ScrollView
    private var expandedComponents = HashSet<String>()

    init {
        orientation = VERTICAL
        setBackgroundColor(Theme.SURFACE)

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 8f), Theme.dp(context, 6f), Theme.dp(context, 8f))
            setBackgroundColor(Theme.SURFACE_ALT)
        }
        val title = Theme.text(context, "INSPECTOR", 11f, Theme.TEXT_DIM).apply { letterSpacing = 0.12f }
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(header)
        addView(Theme.divider(context))

        scrollView = ScrollView(context).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        content.orientation = VERTICAL
        content.setPadding(0, 0, 0, Theme.dp(context, 32f))
        scrollView.addView(content)
        addView(scrollView)
    }

    fun setEntity(entity: Entity?) {
        selectedEntityId = entity?.id ?: -1
        rebuild()
    }

    fun refresh() = rebuild()

    fun rebuild() {
        content.removeAllViews()
        val sc = scene
        val entity = sc?.world?.entities?.firstOrNull { it.id == selectedEntityId }
        if (sc == null || entity == null) {
            content.addView(emptyState())
            return
        }

        addIdentitySection(entity)
        addTransformSection(entity)
        addComponents(entity)

        content.addView(Theme.spacer(context, 8f))
        val addButton = Theme.actionButton(context, "＋  Add Component", false, Theme.ACCENT) {
            showAddComponentDialog(entity)
        }
        val addParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        addParams.setMargins(Theme.dp(context, 10f), Theme.dp(context, 4f), Theme.dp(context, 10f), Theme.dp(context, 4f))
        content.addView(addButton, addParams)
    }

    private fun emptyState(): View {
        val column = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(Theme.dp(context, 16f), Theme.dp(context, 40f), Theme.dp(context, 16f), Theme.dp(context, 16f))
        }
        column.addView(Theme.text(context, "◇", 30f, Theme.TEXT_FAINT).apply { gravity = Gravity.CENTER })
        column.addView(Theme.text(context, "Nothing selected", 13f, Theme.TEXT_DIM).apply {
            gravity = Gravity.CENTER
            setPadding(0, Theme.dp(context, 8f), 0, Theme.dp(context, 4f))
        })
        column.addView(Theme.text(context, "Select an object in the Hierarchy or the Scene view to edit its properties.", 11.5f, Theme.TEXT_FAINT).apply {
            gravity = Gravity.CENTER
        })
        return column
    }

    private fun addIdentitySection(entity: Entity) {
        val nameField = EditText(context).apply {
            setText(entity.name)
            setTextColor(Theme.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setBackgroundColor(AndroidColor.TRANSPARENT)
            setPadding(0, 0, 0, 0)
            setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    val newName = text.toString().trim()
                    if (newName.isNotEmpty() && newName != entity.name) {
                        onEntityRenamed?.invoke(entity, newName)
                        onChanged?.invoke()
                    }
                }
            }
        }
        val nameRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 10f), Theme.dp(context, 10f), Theme.dp(context, 4f))
        }
        val icon = Theme.text(context, "◇", 16f, Theme.ACCENT)
        nameRow.addView(icon, LinearLayout.LayoutParams(Theme.dp(context, 22f), ViewGroup.LayoutParams.WRAP_CONTENT))
        nameRow.addView(nameField, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val activeToggle = TextView(context).apply {
            text = if (entity.isActive) "Active" else "Inactive"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTextColor(if (entity.isActive) Theme.SUCCESS else Theme.TEXT_FAINT)
            setPadding(Theme.dp(context, 8f), Theme.dp(context, 3f), Theme.dp(context, 8f), Theme.dp(context, 3f))
            background = Theme.rounded(Theme.SURFACE, Theme.BORDER, 10f, 1f, context)
            setOnClickListener {
                entity.isActive = !entity.isActive
                text = if (entity.isActive) "Active" else "Inactive"
                setTextColor(if (entity.isActive) Theme.SUCCESS else Theme.TEXT_FAINT)
                onChanged?.invoke()
            }
        }
        nameRow.addView(activeToggle)
        content.addView(nameRow)

        val tagRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 2f), Theme.dp(context, 10f), Theme.dp(context, 6f))
        }
        tagRow.addView(Theme.label(context, "Tag"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.35f))
        val tagField = Theme.field(context, entity.tag, onChanged = { value ->
            entity.tag = value.trim().ifBlank { "Untagged" }
            onChanged?.invoke()
        })
        tagRow.addView(tagField, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.65f))
        content.addView(tagRow)

        val layerRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 2f), Theme.dp(context, 10f), Theme.dp(context, 6f))
        }
        layerRow.addView(Theme.label(context, "Layer"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.35f))
        val layerField = Theme.field(context, entity.layer.toString(), numeric = true) { value ->
            value.toIntOrNull()?.let { entity.layer = it; onChanged?.invoke() }
        }
        layerRow.addView(layerField, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.65f))
        content.addView(layerRow)
        content.addView(Theme.divider(context))
    }

    private fun addTransformSection(entity: Entity) {
        val transform = entity.getComponent<Transform>() ?: entity.addComponent()
        addComponentHeader("Transform", entity, "Transform", removable = false) { }
        content.addView(Theme.vec2Row(context, "Position", transform.position.x, transform.position.y) { x, y ->
            transform.position = Vec2(x, y); onChanged?.invoke()
        })
        content.addView(Theme.propertyRow(context, "Rotation", Theme.format(transform.rotation), true) { value ->
            value.toFloatOrNull()?.let { transform.rotation = it; onChanged?.invoke() }
        })
        content.addView(Theme.vec2Row(context, "Scale", transform.scale.x, transform.scale.y) { x, y ->
            transform.scale = Vec2(x, y); onChanged?.invoke()
        })
        content.addView(Theme.divider(context))
    }

    private fun addComponents(entity: Entity) {
        for (component in entity.getAllComponents()) {
            when (component) {
                is Transform -> {}
                is SpriteRenderer -> addSpriteRendererSection(entity, component)
                is ShapeRenderer -> addShapeSection(entity, component)
                is CameraComponent -> addCameraSection(entity, component)
                is RigidBody2D -> addRigidbodySection(entity, component)
                is BoxCollider2D -> addBoxColliderSection(entity, component)
                is CircleCollider2D -> addCircleColliderSection(entity, component)
                is PolygonCollider2D -> addPolygonColliderSection(entity, component)
                is ParticleSystem -> addParticleSection(entity, component)
                is Animator -> addAnimatorSection(entity, component)
                is AudioSource -> addAudioSection(entity, component)
                is Tilemap -> addTilemapSection(entity, component)
                is Light2D -> addLightSection(entity, component)
                is WorldText -> addWorldTextSection(entity, component)
                is Canvas -> addCanvasSection(entity, component)
                is RectTransform -> addRectTransformSection(entity, component)
                is ScriptHolder -> addScriptSection(entity, component)
                is ScriptComponent -> addScriptComponentSection(entity, component)
                is TriggerArea -> addTriggerSection(entity, component)
                is DamageSource -> addDamageSection(entity, component)
                else -> {
                    addComponentHeader(component.typeName, entity, component.javaClass.simpleName, removable = true) {
                        entity.removeComponent(component.javaClass)
                    }
                }
            }
        }
    }

    private fun addComponentHeader(
        title: String,
        entity: Entity,
        typeKey: String,
        removable: Boolean,
        icon: String = "◈",
        onRemove: () -> Unit
    ) {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 8f), Theme.dp(context, 8f), Theme.dp(context, 8f))
            setBackgroundColor(Theme.SURFACE_ALT)
        }
        row.addView(Theme.text(context, icon, 12f, Theme.ACCENT), LinearLayout.LayoutParams(Theme.dp(context, 20f), ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(Theme.text(context, title, 12.5f, Theme.TEXT).apply { letterSpacing = 0.02f },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (removable) {
            val remove = Theme.text(context, "✕", 12f, Theme.TEXT_FAINT).apply {
                setPadding(Theme.dp(context, 8f), Theme.dp(context, 2f), Theme.dp(context, 4f), Theme.dp(context, 2f))
                setOnClickListener {
                    onRemove()
                    onComponentRemoved?.invoke(entity, typeKey)
                    onChanged?.invoke()
                    rebuild()
                }
            }
            row.addView(remove)
        }
        content.addView(row)
    }

    // ---------------------------------------------------------------- sprites

    private fun addSpriteRendererSection(entity: Entity, renderer: SpriteRenderer) {
        addComponentHeader("Sprite Renderer", entity, "SpriteRenderer", removable = true, icon = "🖼") {
            entity.removeComponent<SpriteRenderer>()
        }
        val sprite = renderer.sprite
        val assetRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 4f), Theme.dp(context, 10f), Theme.dp(context, 4f))
        }
        assetRow.addView(Theme.label(context, "Sprite"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.35f))
        val pathView = Theme.text(context, sprite?.texturePath?.ifBlank { "None (placeholder)" } ?: "None (placeholder)",
            12f, if (sprite?.texturePath.isNullOrBlank()) Theme.TEXT_FAINT else Theme.ACCENT).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            setPadding(Theme.dp(context, 6f), Theme.dp(context, 4f), Theme.dp(context, 6f), Theme.dp(context, 4f))
            background = Theme.rounded(Theme.SURFACE, Theme.BORDER, 6f, 1f, context)
            setOnClickListener { onRequestSpritePicker?.invoke(sprite?.texturePath ?: "") }
        }
        assetRow.addView(pathView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.65f))
        content.addView(assetRow)

        content.addView(Theme.vec2Row(context, "Size", renderer.size.x, renderer.size.y) { x, y ->
            renderer.size = Vec2(x, y); onChanged?.invoke()
        })
        content.addView(Theme.propertyRow(context, "Sorting", renderer.orderInLayer.toString(), true) { value ->
            value.toIntOrNull()?.let { renderer.orderInLayer = it; onChanged?.invoke() }
        })
        content.addView(Theme.toggleRow(context, "Flip X", sprite?.flipX ?: false) {
            sprite?.flipX = it; onChanged?.invoke()
        })
        content.addView(Theme.toggleRow(context, "Flip Y", sprite?.flipY ?: false) {
            sprite?.flipY = it; onChanged?.invoke()
        })
        content.addView(colorRow("Color", sprite?.color ?: Color.WHITE) { color ->
            sprite?.color = color; onChanged?.invoke()
        })
        content.addView(Theme.divider(context))
    }

    private fun addShapeSection(entity: Entity, shape: ShapeRenderer) {
        addComponentHeader("Shape Renderer", entity, "ShapeRenderer", removable = true, icon = "▰") {
            entity.removeComponent<ShapeRenderer>()
        }
        val shapeRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 4f), Theme.dp(context, 10f), Theme.dp(context, 4f))
        }
        shapeRow.addView(Theme.label(context, "Shape"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.35f))
        for (type in ShapeRenderer.Shape.values()) {
            val chip = Theme.chip(context, type.name.lowercase().replaceFirstChar { it.uppercase() }, shape.shape == type) {
                shape.shape = type; onChanged?.invoke(); rebuild()
            }
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.2f)
            params.setMargins(Theme.dp(context, 2f), 0, Theme.dp(context, 2f), 0)
            shapeRow.addView(chip, params)
        }
        content.addView(shapeRow)
        content.addView(Theme.vec2Row(context, "Size", shape.size.x, shape.size.y) { x, y ->
            shape.size = Vec2(x, y); onChanged?.invoke()
        })
        content.addView(Theme.toggleRow(context, "Outline", shape.outline) { shape.outline = it; onChanged?.invoke() })
        content.addView(colorRow("Color", shape.color) { color -> shape.color = color; onChanged?.invoke() })
        content.addView(Theme.divider(context))
    }

    // --------------------------------------------------------------- cameras

    private fun addCameraSection(entity: Entity, camera: CameraComponent) {
        addComponentHeader("Camera", entity, "CameraComponent", removable = true, icon = "🎥") {
            entity.removeComponent<CameraComponent>()
        }
        content.addView(Theme.toggleRow(context, "Main Camera", camera.isMain) { camera.isMain = it; onChanged?.invoke() })
        content.addView(Theme.sliderRow(context, "Orthographic Size", camera.orthographicSize, 0.5f, 40f) {
            camera.orthographicSize = it; onChanged?.invoke()
        })
        content.addView(Theme.sliderRow(context, "Zoom", camera.zoom, 0.1f, 5f) {
            camera.zoom = it; onChanged?.invoke()
        })
        content.addView(colorRow("Background", camera.backgroundColor) {
            camera.backgroundColor = it; onChanged?.invoke()
        })
        content.addView(Theme.toggleRow(context, "Follow Target", camera.followTarget != null) { enabled ->
            if (enabled) {
                val target = scene?.findEntitiesByTag("Player")?.firstOrNull() ?: scene?.world?.entities?.firstOrNull { it.id != entity.id }
                camera.followTarget = target
            } else camera.followTarget = null
            onChanged?.invoke()
        })
        content.addView(Theme.divider(context))
    }

    // ---------------------------------------------------------------- physics

    private fun addRigidbodySection(entity: Entity, body: RigidBody2D) {
        addComponentHeader("Rigidbody 2D", entity, "RigidBody2D", removable = true, icon = "⚙") {
            entity.removeComponent<RigidBody2D>()
        }
        val typeRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 4f), Theme.dp(context, 10f), Theme.dp(context, 4f))
        }
        typeRow.addView(Theme.label(context, "Body Type"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.35f))
        for (type in RigidBody2D.BodyType.values()) {
            val chip = Theme.chip(context, type.name.lowercase().replaceFirstChar { it.uppercase() }, body.bodyType == type) {
                body.bodyType = type; onChanged?.invoke(); rebuild()
            }
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.22f)
            params.setMargins(Theme.dp(context, 2f), 0, Theme.dp(context, 2f), 0)
            typeRow.addView(chip, params)
        }
        content.addView(typeRow)
        content.addView(Theme.propertyRow(context, "Mass", Theme.format(body.mass)) {
            it.toFloatOrNull()?.let { v -> body.mass = v.coerceAtLeast(0.001f); onChanged?.invoke() }
        })
        content.addView(Theme.sliderRow(context, "Gravity Scale", body.gravityScale, 0f, 10f) {
            body.gravityScale = it; onChanged?.invoke()
        })
        content.addView(Theme.sliderRow(context, "Linear Drag", body.linearDrag, 0f, 5f) {
            body.linearDrag = it; onChanged?.invoke()
        })
        content.addView(Theme.sliderRow(context, "Bounciness", body.bounciness, 0f, 1f) {
            body.bounciness = it; onChanged?.invoke()
        })
        content.addView(Theme.toggleRow(context, "Use Gravity", body.useGravity) { body.useGravity = it; onChanged?.invoke() })
        content.addView(Theme.toggleRow(context, "Freeze Rotation", body.freezeRotation) { body.freezeRotation = it; onChanged?.invoke() })
        content.addView(Theme.divider(context))
    }

    private fun addBoxColliderSection(entity: Entity, collider: BoxCollider2D) {
        addComponentHeader("Box Collider 2D", entity, "BoxCollider2D", removable = true, icon = "□") {
            entity.removeComponent<BoxCollider2D>()
        }
        content.addView(Theme.vec2Row(context, "Size", collider.size.x, collider.size.y) { x, y ->
            collider.size = Vec2(x, y); onChanged?.invoke()
        })
        content.addView(Theme.vec2Row(context, "Offset", collider.offset.x, collider.offset.y) { x, y ->
            collider.offset = Vec2(x, y); onChanged?.invoke()
        })
        content.addView(Theme.toggleRow(context, "Is Trigger", collider.isTrigger) { collider.isTrigger = it; onChanged?.invoke() })
        content.addView(Theme.divider(context))
    }

    private fun addCircleColliderSection(entity: Entity, collider: CircleCollider2D) {
        addComponentHeader("Circle Collider 2D", entity, "CircleCollider2D", removable = true, icon = "○") {
            entity.removeComponent<CircleCollider2D>()
        }
        content.addView(Theme.sliderRow(context, "Radius", collider.radius, 0.05f, 5f) {
            collider.radius = it; onChanged?.invoke()
        })
        content.addView(Theme.vec2Row(context, "Offset", collider.offset.x, collider.offset.y) { x, y ->
            collider.offset = Vec2(x, y); onChanged?.invoke()
        })
        content.addView(Theme.toggleRow(context, "Is Trigger", collider.isTrigger) { collider.isTrigger = it; onChanged?.invoke() })
        content.addView(Theme.divider(context))
    }

    private fun addPolygonColliderSection(entity: Entity, collider: PolygonCollider2D) {
        addComponentHeader("Polygon Collider 2D", entity, "PolygonCollider2D", removable = true, icon = "⬟") {
            entity.removeComponent<PolygonCollider2D>()
        }
        content.addView(Theme.text(context, "${collider.points.size} points", 11.5f, Theme.TEXT_DIM).apply {
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 2f), Theme.dp(context, 10f), Theme.dp(context, 2f))
        })
        content.addView(Theme.toggleRow(context, "Is Trigger", collider.isTrigger) { collider.isTrigger = it; onChanged?.invoke() })
        content.addView(Theme.divider(context))
    }

    // -------------------------------------------------------------- particles

    private fun addParticleSection(entity: Entity, particles: ParticleSystem) {
        addComponentHeader("Particle System", entity, "ParticleSystem", removable = true, icon = "✳") {
            entity.removeComponent<ParticleSystem>()
        }
        content.addView(Theme.sliderRow(context, "Emission Rate", particles.emissionRate, 0f, 200f) {
            particles.emissionRate = it; onChanged?.invoke()
        })
        content.addView(Theme.sliderRow(context, "Lifetime", particles.lifetime, 0.1f, 10f) {
            particles.lifetime = it; onChanged?.invoke()
        })
        content.addView(Theme.sliderRow(context, "Start Speed", particles.startSpeed, 0f, 20f) {
            particles.startSpeed = it; onChanged?.invoke()
        })
        content.addView(Theme.sliderRow(context, "Start Size", particles.startSize, 0.01f, 3f) {
            particles.startSize = it; onChanged?.invoke()
        })
        content.addView(Theme.sliderRow(context, "Gravity", particles.gravityModifier, -3f, 3f) {
            particles.gravityModifier = it; onChanged?.invoke()
        })
        content.addView(colorRow("Start Color", particles.startColor) { particles.startColor = it; onChanged?.invoke() })
        content.addView(colorRow("End Color", particles.endColor) { particles.endColor = it; onChanged?.invoke() })
        content.addView(Theme.divider(context))
    }

    private fun addAnimatorSection(entity: Entity, animator: Animator) {
        addComponentHeader("Animator", entity, "Animator", removable = true, icon = "▶") {
            entity.removeComponent<Animator>()
        }
        content.addView(Theme.propertyRow(context, "Speed", Theme.format(animator.speed)) {
            it.toFloatOrNull()?.let { v -> animator.speed = v; onChanged?.invoke() }
        })
        content.addView(Theme.toggleRow(context, "Loop", animator.loop) { animator.loop = it; onChanged?.invoke() })
        val clips = animator.clips.keys.toList()
        content.addView(Theme.text(context, if (clips.isEmpty()) "No clips assigned" else "Clips: ${clips.joinToString()}", 11.5f, Theme.TEXT_DIM).apply {
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 2f), Theme.dp(context, 10f), Theme.dp(context, 2f))
        })
        content.addView(Theme.divider(context))
    }

    private fun addAudioSection(entity: Entity, audio: AudioSource) {
        addComponentHeader("Audio Source", entity, "AudioSource", removable = true, icon = "🔊") {
            entity.removeComponent<AudioSource>()
        }
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 4f), Theme.dp(context, 10f), Theme.dp(context, 4f))
        }
        row.addView(Theme.label(context, "Clip"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.35f))
        val clipView = Theme.text(context, audio.clipName.ifBlank { "None" }, 12f,
            if (audio.clipName.isBlank()) Theme.TEXT_FAINT else Theme.ACCENT).apply {
            setPadding(Theme.dp(context, 6f), Theme.dp(context, 4f), Theme.dp(context, 6f), Theme.dp(context, 4f))
            background = Theme.rounded(Theme.SURFACE, Theme.BORDER, 6f, 1f, context)
            setOnClickListener { onRequestAudioPicker?.invoke(audio.clipName) }
        }
        row.addView(clipView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.65f))
        content.addView(row)
        content.addView(Theme.sliderRow(context, "Volume", audio.volume, 0f, 1f) { audio.volume = it; onChanged?.invoke() })
        content.addView(Theme.sliderRow(context, "Pitch", audio.pitch, 0.5f, 2f) { audio.pitch = it; onChanged?.invoke() })
        content.addView(Theme.toggleRow(context, "Loop", audio.loop) { audio.loop = it; onChanged?.invoke() })
        content.addView(Theme.toggleRow(context, "Play On Awake", audio.playOnAwake) { audio.playOnAwake = it; onChanged?.invoke() })
        content.addView(Theme.divider(context))
    }

    private fun addTilemapSection(entity: Entity, tilemap: Tilemap) {
        addComponentHeader("Tilemap", entity, "Tilemap", removable = true, icon = "▦") {
            entity.removeComponent<Tilemap>()
        }
        content.addView(Theme.vec2Row(context, "Tile Size", tilemap.tileSize.x, tilemap.tileSize.y) { x, y ->
            tilemap.tileSize = Vec2(x, y); onChanged?.invoke()
        })
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 4f), Theme.dp(context, 10f), Theme.dp(context, 4f))
        }
        row.addView(Theme.label(context, "Tileset"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.35f))
        val tilesetView = Theme.text(context, tilemap.tilesetName.ifBlank { "None" }, 12f,
            if (tilemap.tilesetName.isBlank()) Theme.TEXT_FAINT else Theme.ACCENT).apply {
            setPadding(Theme.dp(context, 6f), Theme.dp(context, 4f), Theme.dp(context, 6f), Theme.dp(context, 4f))
            background = Theme.rounded(Theme.SURFACE, Theme.BORDER, 6f, 1f, context)
            setOnClickListener { onRequestSpritePicker?.invoke(tilemap.tilesetName) }
        }
        row.addView(tilesetView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.65f))
        content.addView(row)
        content.addView(Theme.propertyRow(context, "Tiles Per Row", tilemap.tilesPerRow.toString()) {
            it.toIntOrNull()?.let { v -> tilemap.tilesPerRow = v.coerceAtLeast(1); onChanged?.invoke() }
        })
        content.addView(Theme.text(context, "${tilemap.tiles.size} tiles painted", 11.5f, Theme.TEXT_DIM).apply {
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 2f), Theme.dp(context, 10f), Theme.dp(context, 2f))
        })
        content.addView(Theme.actionButton(context, "Clear Tilemap", false, Theme.DANGER) {
            tilemap.clear(); onChanged?.invoke(); rebuild()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(Theme.dp(context, 10f), Theme.dp(context, 4f), Theme.dp(context, 10f), Theme.dp(context, 4f))
        })
        content.addView(Theme.divider(context))
    }

    private fun addLightSection(entity: Entity, light: Light2D) {
        addComponentHeader("Light 2D", entity, "Light2D", removable = true, icon = "💡") {
            entity.removeComponent<Light2D>()
        }
        content.addView(Theme.sliderRow(context, "Intensity", light.intensity, 0f, 4f) { light.intensity = it; onChanged?.invoke() })
        content.addView(Theme.sliderRow(context, "Radius", light.radius, 0.2f, 30f) { light.radius = it; onChanged?.invoke() })
        content.addView(Theme.sliderRow(context, "Falloff", light.falloff, 0.1f, 5f) { light.falloff = it; onChanged?.invoke() })
        content.addView(colorRow("Color", light.color) { light.color = it; onChanged?.invoke() })
        content.addView(Theme.divider(context))
    }

    private fun addWorldTextSection(entity: Entity, text: WorldText) {
        addComponentHeader("World Text", entity, "WorldText", removable = true, icon = "T") {
            entity.removeComponent<WorldText>()
        }
        content.addView(Theme.propertyRow(context, "Text", text.text, false) {
            text.text = it; onChanged?.invoke()
        })
        content.addView(Theme.sliderRow(context, "Font Size", text.fontSize, 8f, 128f) { text.fontSize = it; onChanged?.invoke() })
        content.addView(colorRow("Color", text.color) { text.color = it; onChanged?.invoke() })
        content.addView(Theme.divider(context))
    }

    private fun addCanvasSection(entity: Entity, canvas: Canvas) {
        addComponentHeader("Canvas", entity, "Canvas", removable = true, icon = "▭") {
            entity.removeComponent<Canvas>()
        }
        content.addView(Theme.propertyRow(context, "Sorting Order", canvas.sortingOrder.toString()) {
            it.toIntOrNull()?.let { v -> canvas.sortingOrder = v; onChanged?.invoke() }
        })
        content.addView(Theme.vec2Row(context, "Reference", canvas.referenceSize.x, canvas.referenceSize.y) { x, y ->
            canvas.referenceSize = Vec2(x, y); onChanged?.invoke()
        })
        content.addView(Theme.divider(context))
    }

    private fun addRectTransformSection(entity: Entity, rect: RectTransform) {
        addComponentHeader("Rect Transform", entity, "RectTransform", removable = true, icon = "⊞") {
            entity.removeComponent<RectTransform>()
        }
        content.addView(Theme.vec2Row(context, "Position", rect.anchoredPosition.x, rect.anchoredPosition.y) { x, y ->
            rect.anchoredPosition = Vec2(x, y); onChanged?.invoke()
        })
        content.addView(Theme.vec2Row(context, "Size", rect.sizeDelta.x, rect.sizeDelta.y) { x, y ->
            rect.sizeDelta = Vec2(x, y); onChanged?.invoke()
        })
        content.addView(Theme.divider(context))
    }

    private fun addScriptSection(entity: Entity, holder: ScriptHolder) {
        addComponentHeader(holder.script.javaClass.simpleName, entity, "Script", removable = true, icon = "⌘") {
            entity.removeComponent<ScriptHolder>()
        }
        content.addView(Theme.text(context, ScriptRegistry.builtIn.getDescription(holder.script.javaClass.simpleName),
            11.5f, Theme.TEXT_DIM).apply {
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 2f), Theme.dp(context, 10f), Theme.dp(context, 6f))
        })
        content.addView(Theme.divider(context))
    }

    private fun addScriptComponentSection(entity: Entity, script: ScriptComponent) {
        addComponentHeader(script.typeName, entity, "ScriptComponent", removable = true, icon = "⌘") {
            entity.removeComponent<ScriptComponent>()
        }
        content.addView(Theme.propertyRow(context, "Script Name", script.scriptName, false) {
            script.scriptName = it; onChanged?.invoke()
        })
        val names = ScriptRegistry.builtIn.getNames()
        if (names.isNotEmpty()) {
            content.addView(Theme.text(context, "Available: " + names.joinToString(", "), 10.5f, Theme.TEXT_FAINT).apply {
                setPadding(Theme.dp(context, 10f), 0, Theme.dp(context, 10f), Theme.dp(context, 4f))
            })
        }
        content.addView(Theme.text(context, "Missing script reference. Attach a built-in script from Add Component.",
            11.5f, Theme.WARNING).apply {
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 2f), Theme.dp(context, 10f), Theme.dp(context, 6f))
        })
        content.addView(Theme.divider(context))
    }

    private fun addTriggerSection(entity: Entity, trigger: TriggerArea) {
        addComponentHeader("Trigger Area", entity, "TriggerArea", removable = true, icon = "◈") {
            entity.removeComponent<TriggerArea>()
        }
        content.addView(Theme.vec2Row(context, "Size", trigger.size.x, trigger.size.y) { x, y ->
            trigger.size = Vec2(x, y); onChanged?.invoke()
        })
        content.addView(Theme.propertyRow(context, "Target Tag", trigger.targetTag, false) {
            trigger.targetTag = it; onChanged?.invoke()
        })
        content.addView(Theme.divider(context))
    }

    private fun addDamageSection(entity: Entity, damage: DamageSource) {
        addComponentHeader("Damage Source", entity, "DamageSource", removable = true, icon = "⚔") {
            entity.removeComponent<DamageSource>()
        }
        content.addView(Theme.sliderRow(context, "Damage", damage.damage, 1f, 100f) { damage.damage = it; onChanged?.invoke() })
        content.addView(Theme.divider(context))
    }

    private fun colorRow(label: String, color: Color, onChanged: (Color) -> Unit): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 6f), Theme.dp(context, 10f), Theme.dp(context, 6f))
        }
        row.addView(Theme.label(context, label), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val swatch = Theme.colorSwatch(context, color.toInt()) {
            onRequestColorPicker?.invoke(color) { picked -> onChanged(picked); rebuild() }
        }
        row.addView(swatch, LinearLayout.LayoutParams(Theme.dp(context, 46f), Theme.dp(context, 24f)))
        return row
    }

    // ------------------------------------------------------- add component

    private fun showAddComponentDialog(entity: Entity) {
        val options = COMPONENT_TYPES
        android.app.AlertDialog.Builder(context)
            .setTitle("Add Component")
            .setItems(options.map { it.second }.toTypedArray()) { _, which ->
                val key = options[which].first
                addComponentByKey(entity, key)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun addComponentByKey(entity: Entity, key: String) {
        val added = try {
            when (key) {
                "SpriteRenderer" -> entity.addComponent<SpriteRenderer>()
                "ShapeRenderer" -> entity.addComponent<ShapeRenderer>()
                "CameraComponent" -> entity.addComponent<CameraComponent>()
                "RigidBody2D" -> entity.addComponent<RigidBody2D>()
                "BoxCollider2D" -> entity.addComponent<BoxCollider2D>().apply { size = Vec2(1f, 1f) }
                "CircleCollider2D" -> entity.addComponent<CircleCollider2D>()
                "PolygonCollider2D" -> entity.addComponent<PolygonCollider2D>()
                "ParticleSystem" -> entity.addComponent<ParticleSystem>()
                "Animator" -> entity.addComponent<Animator>()
                "AudioSource" -> entity.addComponent<AudioSource>()
                "Tilemap" -> entity.addComponent<Tilemap>().apply { tileSize = Vec2(1f, 1f) }
                "Light2D" -> entity.addComponent<Light2D>()
                "WorldText" -> entity.addComponent<WorldText>()
                "Canvas" -> entity.addComponent<Canvas>()
                "RectTransform" -> entity.addComponent<RectTransform>()
                "TriggerArea" -> entity.addComponent<TriggerArea>()
                "DamageSource" -> entity.addComponent<DamageSource>()
                else -> {
                    val script = ScriptRegistry.builtIn.create(key)
                    if (script != null) {
                        val holder = entity.addComponent<ScriptHolder>()
                        holder.script = script
                    } else null
                }
            }
        } catch (e: Exception) { null }

        if (added != null) {
            onComponentAdded?.invoke(entity, key)
            onChanged?.invoke()
            rebuild()
            onStatus?.invoke("Added $key")
        } else {
            onStatus?.invoke("Could not add $key")
        }
    }

    companion object {
        val COMPONENT_TYPES: List<Pair<String, String>> = listOf(
            "SpriteRenderer" to "Sprite Renderer",
            "ShapeRenderer" to "Shape Renderer",
            "CameraComponent" to "Camera",
            "RigidBody2D" to "Rigidbody 2D",
            "BoxCollider2D" to "Box Collider 2D",
            "CircleCollider2D" to "Circle Collider 2D",
            "PolygonCollider2D" to "Polygon Collider 2D",
            "ParticleSystem" to "Particle System",
            "Animator" to "Animator",
            "AudioSource" to "Audio Source",
            "Tilemap" to "Tilemap",
            "Light2D" to "Light 2D",
            "WorldText" to "World Text",
            "Canvas" to "Canvas",
            "RectTransform" to "Rect Transform",
            "TriggerArea" to "Trigger Area",
            "DamageSource" to "Damage Source",
            "PlatformerController" to "Script: Platformer Controller",
            "TopDownController" to "Script: Top Down Controller",
            "SideScrollerCamera" to "Script: Camera Follow",
            "HealthSystem" to "Script: Health System",
            "EnemyPatrol" to "Script: Enemy Patrol",
            "CoinPickup" to "Script: Coin Pickup",
            "MovingPlatform" to "Script: Moving Platform",
            "EnemyChase" to "Script: Enemy Chase",
            "Rotator" to "Script: Rotator",
            "Bobbing" to "Script: Bobbing",
            "DestroyAfterTime" to "Script: Destroy After Time",
            "Spawner" to "Script: Spawner"
        )
    }
}
