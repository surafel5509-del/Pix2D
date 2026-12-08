package com.pix2d.engine.renderer

import android.opengl.GLES30
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.Mat4
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Batched 2D sprite renderer. Vertices are interleaved:
 * position(3) + uv(2) + color(4) = 9 floats.
 */
class SpriteBatch(private val maxSprites: Int = 8192, private val useParticles: Boolean = false) {
    private val maxVertices = maxSprites * 4
    private val maxIndices = maxSprites * 6
    private val vertexData = FloatArray(maxVertices * VERTEX_SIZE)
    private val indexData = IntArray(maxIndices)

    private var vertexCount = 0
    private var indexCount = 0
    private var vaoId = 0
    private var vboId = 0
    private var eboId = 0
    private var shader: ShaderProgram? = null
    private var projection: Mat4 = Mat4()
    private var view: Mat4 = Mat4()
    private var currentTexture: Texture? = null
    private var isActive = false
    private var isInitialized = false

    var drawCallCount: Int = 0
        private set
    var spriteCount: Int = 0
        private set

    init {
        var i = 0
        while (i < maxSprites) {
            val base = i * 6
            val v = i * 4
            indexData[base] = v
            indexData[base + 1] = v + 1
            indexData[base + 2] = v + 2
            indexData[base + 3] = v + 2
            indexData[base + 4] = v + 1
            indexData[base + 5] = v + 3
            i++
        }
    }

    fun init(): Boolean {
        if (isInitialized) return true
        val program = ShaderProgram(Shaders.SPRITE_VERTEX, Shaders.SPRITE_FRAGMENT)
        if (!program.compile()) return false
        shader = program

        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        vaoId = vaos[0]
        GLES30.glBindVertexArray(vaoId)

        val vbos = IntArray(1)
        GLES30.glGenBuffers(1, vbos, 0)
        vboId = vbos[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertexData.size * 4, null, GLES30.GL_DYNAMIC_DRAW)

        val ebos = IntArray(1)
        GLES30.glGenBuffers(1, ebos, 0)
        eboId = ebos[0]
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, eboId)
        val indexBuffer = ByteBuffer.allocateDirect(indexData.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
        indexBuffer.put(indexData).position(0)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indexData.size * 4, indexBuffer, GLES30.GL_STATIC_DRAW)

        val stride = VERTEX_SIZE * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, stride, 5 * 4)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        isInitialized = true
        return true
    }

    fun begin(camera: Camera) = begin(camera.projectionMatrix, camera.viewMatrix)

    fun begin(projectionMatrix: Mat4, viewMatrix: Mat4) {
        val program = shader ?: return
        if (!isInitialized) init()
        vertexCount = 0
        indexCount = 0
        drawCallCount = 0
        spriteCount = 0
        currentTexture = null
        projection = projectionMatrix
        view = viewMatrix
        isActive = true
        program.use()
        program.setMat4("uProjection", projection)
        program.setMat4("uView", view)
        program.setFloat("uOpacity", 1f)
        program.setInt("uTexture", 0)
    }

    /**
     * Queues a textured quad. [transform] maps a unit quad (-0.5..0.5) into world space.
     */
    fun draw(
        texture: Texture?,
        transform: Mat4,
        color: Color = Color.WHITE,
        uv: Rect = Rect(0f, 0f, 1f, 1f),
        flipX: Boolean = false,
        flipY: Boolean = false,
        pivotOffset: Vec2 = Vec2.ZERO
    ) {
        if (!isActive) return
        val tex = texture ?: Texture.white()
        if (tex !== currentTexture) {
            flush()
            currentTexture = tex
        }
        if (vertexCount + 4 > maxVertices || indexCount + 6 > maxIndices) flush()

        val px = pivotOffset.x
        val py = pivotOffset.y
        val corners = CORNERS
        val u0 = uv.x; val v0 = uv.y
        val u1 = uv.x + uv.width; val v1 = uv.y + uv.height

        val xs = floatArrayOf(u0, u1, u1, u0)
        val ys = floatArrayOf(v0, v0, v1, v1)
        var i = 0
        while (i < 4) {
            val corner = corners[i]
            val world = transform.transformPoint(Vec2(corner.x - px, corner.y - py))
            val offset = vertexCount * VERTEX_SIZE
            vertexData[offset] = world.x
            vertexData[offset + 1] = world.y
            vertexData[offset + 2] = 0f
            vertexData[offset + 3] = if (flipX) uv.x + uv.width - (xs[i] - uv.x) else xs[i]
            vertexData[offset + 4] = if (flipY) uv.y + uv.height - (ys[i] - uv.y) else ys[i]
            vertexData[offset + 5] = color.r
            vertexData[offset + 6] = color.g
            vertexData[offset + 7] = color.b
            vertexData[offset + 8] = color.a
            vertexCount++
            i++
        }
        indexCount += 6
        spriteCount++
    }

    /** Draws a solid colored quad in world space. */
    fun drawQuad(position: Vec2, size: Vec2, color: Color, rotation: Float = 0f) {
        draw(null, Mat4.createTRS(position, rotation, size), color)
    }

    fun drawRect(rect: Rect, color: Color) {
        draw(null, Mat4.createTRS(rect.center, 0f, Vec2(rect.width, rect.height)), color)
    }

    fun drawLine(from: Vec2, to: Vec2, thickness: Float, color: Color) {
        val delta = to - from
        val length = delta.length()
        if (length < 0.0001f) return
        val center = (from + to) * 0.5f
        val angle = delta.angleDegrees()
        draw(null, Mat4.createTRS(center, angle, Vec2(length, thickness)), color)
    }

    fun drawCircle(center: Vec2, radius: Float, color: Color, segments: Int = 32) {
        var prev = Vec2(center.x + radius, center.y)
        for (seg in 1..segments) {
            val angle = seg.toFloat() / segments * Math.PI.toFloat() * 2f
            val next = Vec2(center.x + kotlin.math.cos(angle) * radius, center.y + kotlin.math.sin(angle) * radius)
            drawLine(prev, next, radius * 0.08f, color)
            prev = next
        }
    }

    /** Textured quad in screen pixel coordinates (origin bottom-left). */
    fun drawScreen(texture: Texture?, x: Float, y: Float, width: Float, height: Float,
                   screenWidth: Float, screenHeight: Float, color: Color = Color.WHITE) {
        drawScreenRegion(texture, x, y, width, height, Rect(0f, 0f, 1f, 1f), screenWidth, screenHeight, color)
    }

    fun drawScreenRegion(texture: Texture?, x: Float, y: Float, width: Float, height: Float, uv: Rect,
                         screenWidth: Float, screenHeight: Float, color: Color = Color.WHITE) {
        val world = Mat4()
        world.elements[0] = width
        world.elements[5] = height
        world.elements[12] = x + width * 0.5f
        world.elements[13] = y + height * 0.5f
        draw(texture, world, color, uv)
    }

    fun flush() {
        if (indexCount == 0 || !isInitialized) {
            vertexCount = 0
            indexCount = 0
            return
        }
        val program = shader ?: return
        program.use()
        program.setMat4("uProjection", projection)
        program.setMat4("uView", view)
        program.setFloat("uOpacity", 1f)

        GLES30.glBindVertexArray(vaoId)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        val buffer = ByteBuffer.allocateDirect(vertexCount * VERTEX_SIZE * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(vertexData, 0, vertexCount * VERTEX_SIZE).position(0)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, vertexCount * VERTEX_SIZE * 4, buffer)

        val tex = currentTexture ?: Texture.white()
        tex.bind(0)
        program.setInt("uTexture", 0)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
        drawCallCount++
        GLES30.glBindVertexArray(0)

        vertexCount = 0
        indexCount = 0
    }

    fun end() {
        flush()
        isActive = false
        currentTexture = null
    }

    fun dispose() {
        if (vaoId != 0) { val a = intArrayOf(vaoId); GLES30.glDeleteVertexArrays(1, a, 0) }
        if (vboId != 0) { val a = intArrayOf(vboId); GLES30.glDeleteBuffers(1, a, 0) }
        if (eboId != 0) { val a = intArrayOf(eboId); GLES30.glDeleteBuffers(1, a, 0) }
        vaoId = 0; vboId = 0; eboId = 0
        shader?.delete()
        shader = null
        isInitialized = false
    }

    companion object {
        private const val VERTEX_SIZE = 9
        private val CORNERS = arrayOf(
            Vec2(-0.5f, -0.5f), Vec2(0.5f, -0.5f), Vec2(0.5f, 0.5f), Vec2(-0.5f, 0.5f)
        )
    }
}

/** Immediate mode line renderer for gizmos, debug draws and editor overlays. */
class LineRenderer(private val maxLines: Int = 4096) {
    private val vertexData = FloatArray(maxLines * 2 * 6) // pos3 + color3
    private var vertexCount = 0
    private var vaoId = 0
    private var vboId = 0
    private var shader: ShaderProgram? = null
    private var projection: Mat4 = Mat4()
    private var view: Mat4 = Mat4()
    private var isActive = false
    private var isInitialized = false

    fun init(): Boolean {
        if (isInitialized) return true
        val program = ShaderProgram(Shaders.LINE_VERTEX, Shaders.LINE_FRAGMENT)
        if (!program.compile()) return false
        shader = program

        val vaos = IntArray(1); GLES30.glGenVertexArrays(1, vaos, 0); vaoId = vaos[0]
        GLES30.glBindVertexArray(vaoId)
        val vbos = IntArray(1); GLES30.glGenBuffers(1, vbos, 0); vboId = vbos[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertexData.size * 4, null, GLES30.GL_DYNAMIC_DRAW)
        val stride = 6 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glBindVertexArray(0)
        isInitialized = true
        return true
    }

    fun begin(camera: Camera) = begin(camera.projectionMatrix, camera.viewMatrix)

    fun begin(projectionMatrix: Mat4, viewMatrix: Mat4) {
        if (!isInitialized) init()
        projection = projectionMatrix
        view = viewMatrix
        vertexCount = 0
        isActive = true
        shader?.use()
        shader?.setMat4("uProjection", projection)
        shader?.setMat4("uView", view)
    }

    fun drawLine(from: Vec2, to: Vec2, color: Color) {
        if (!isActive || vertexCount + 2 > maxLines * 2) return
        val offset = vertexCount * 6
        vertexData[offset] = from.x; vertexData[offset + 1] = from.y; vertexData[offset + 2] = 0f
        vertexData[offset + 3] = color.r; vertexData[offset + 4] = color.g; vertexData[offset + 5] = color.b
        vertexData[offset + 6] = to.x; vertexData[offset + 7] = to.y; vertexData[offset + 8] = 0f
        vertexData[offset + 9] = color.r; vertexData[offset + 10] = color.g; vertexData[offset + 11] = color.b
        vertexCount += 2
    }

    fun drawLine(from: Vec2, to: Vec2, color: Color, width: Float) {
        if (width <= 1.5f) {
            drawLine(from, to, color)
            return
        }
        val delta = to - from
        val normal = delta.perpendicular().normalized() * (width * 0.5f)
        drawLine(from + normal, to + normal, color)
        drawLine(from - normal, to - normal, color)
    }

    fun drawRect(rect: Rect, color: Color) {
        val bl = Vec2(rect.left, rect.bottom)
        val br = Vec2(rect.right, rect.bottom)
        val tr = Vec2(rect.right, rect.top)
        val tl = Vec2(rect.left, rect.top)
        drawLine(bl, br, color); drawLine(br, tr, color)
        drawLine(tr, tl, color); drawLine(tl, bl, color)
    }

    fun drawCircle(center: Vec2, radius: Float, color: Color, segments: Int = 32) {
        var prev = Vec2(center.x + radius, center.y)
        for (i in 1..segments) {
            val a = i.toFloat() / segments * Math.PI.toFloat() * 2f
            val next = Vec2(center.x + kotlin.math.cos(a) * radius, center.y + kotlin.math.sin(a) * radius)
            drawLine(prev, next, color)
            prev = next
        }
    }

    fun drawPolygon(points: List<Vec2>, color: Color, closed: Boolean = true) {
        if (points.size < 2) return
        for (i in 0 until points.size - 1) drawLine(points[i], points[i + 1], color)
        if (closed && points.size > 2) drawLine(points.last(), points.first(), color)
    }

    fun drawArrow(from: Vec2, to: Vec2, color: Color) {
        drawLine(from, to, color)
        val dir = (to - from).normalized()
        if (dir.isZero()) return
        val head = dir * 0.25f
        drawLine(to, to - head.rotate(25f), color)
        drawLine(to, to - head.rotate(-25f), color)
    }

    fun drawGrid(center: Vec2, extent: Float, spacing: Float, color: Color, majorColor: Color = color) {
        if (spacing <= 0f) return
        val steps = (extent / spacing).toInt().coerceAtMost(400)
        for (i in -steps..steps) {
            val offset = i * spacing
            val c = if (i % 5 == 0) majorColor else color
            drawLine(Vec2(center.x - extent, center.y + offset), Vec2(center.x + extent, center.y + offset), c)
            drawLine(Vec2(center.x + offset, center.y - extent), Vec2(center.x + offset, center.y + extent), c)
        }
    }

    fun drawCross(center: Vec2, size: Float, color: Color) {
        drawLine(Vec2(center.x - size, center.y), Vec2(center.x + size, center.y), color)
        drawLine(Vec2(center.x, center.y - size), Vec2(center.x, center.y + size), color)
    }

    fun end() {
        if (!isActive || vertexCount == 0) { isActive = false; return }
        val program = shader ?: return
        program.use()
        program.setMat4("uProjection", projection)
        program.setMat4("uView", view)
        GLES30.glBindVertexArray(vaoId)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        val buffer = ByteBuffer.allocateDirect(vertexCount * 6 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(vertexData, 0, vertexCount * 6).position(0)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, vertexCount * 6 * 4, buffer)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, vertexCount)
        GLES30.glBindVertexArray(0)
        vertexCount = 0
        isActive = false
    }

    fun dispose() {
        if (vaoId != 0) { val a = intArrayOf(vaoId); GLES30.glDeleteVertexArrays(1, a, 0) }
        if (vboId != 0) { val a = intArrayOf(vboId); GLES30.glDeleteBuffers(1, a, 0) }
        vaoId = 0; vboId = 0
        shader?.delete(); shader = null
        isInitialized = false
    }
}

/** Renders the 2D lighting pass result of a framebuffer to the screen. */
class PostProcessor {
    private var shader: ShaderProgram? = null
    private var quad: VertexArray? = null

    fun init(): Boolean {
        val s = ShaderProgram(Shaders.POST_VERTEX, Shaders.POST_FRAGMENT)
        if (!s.compile()) return false
        shader = s
        val quadVertices = floatArrayOf(
            -1f, -1f, 0f, 0f, 0f,
             1f, -1f, 0f, 1f, 0f,
             1f,  1f, 0f, 1f, 1f,
            -1f,  1f, 0f, 0f, 1f
        )
        quad = VertexArray().create(quadVertices, intArrayOf(0, 1, 2, 2, 3, 0), 5, listOf(0 to 3, 1 to 2))
        return true
    }

    fun render(source: Framebuffer, vignette: Float = 0.35f, saturation: Float = 1.05f) {
        val s = shader ?: return
        s.use()
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, source.colorTextureId)
        s.setInt("uTexture", 0)
        s.setFloat("uVignette", vignette)
        s.setFloat("uSaturation", saturation)
        quad?.bind()
        quad?.drawIndexed()
        quad?.unbind()
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    fun dispose() { shader?.delete(); shader = null; quad?.delete(); quad = null }
}
