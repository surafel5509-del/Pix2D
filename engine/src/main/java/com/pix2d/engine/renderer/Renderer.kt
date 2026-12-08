package com.pix2d.engine.renderer

import android.opengl.GLES30
import android.util.Log
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.Mat4
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Compiled GL program with uniform / attribute caching. */
class ShaderProgram(val vertexSource: String, val fragmentSource: String) {
    var programId: Int = 0
        private set
    private val uniformCache = HashMap<String, Int>()
    private var isCompiled = false

    fun compile(): Boolean {
        if (isCompiled) return programId != 0
        isCompiled = true
        val vertex = compileShader(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fragment = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        if (vertex == 0 || fragment == 0) return false
        programId = GLES30.glCreateProgram()
        GLES30.glAttachShader(programId, vertex)
        GLES30.glAttachShader(programId, fragment)
        GLES30.glLinkProgram(programId)
        val status = IntArray(1)
        GLES30.glGetProgramiv(programId, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vertex)
        GLES30.glDeleteShader(fragment)
        if (status[0] != GLES30.GL_TRUE) {
            Log.e(TAG, "Program link failed: ${GLES30.glGetProgramInfoLog(programId)}")
            GLES30.glDeleteProgram(programId)
            programId = 0
            return false
        }
        return true
    }

    private fun compileShader(type: Int, source: String): Int {
        if (source.isBlank()) return 0
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) return 0
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] != GLES30.GL_TRUE) {
            Log.e(TAG, "Shader compile failed (${if (type == GLES30.GL_VERTEX_SHADER) "vertex" else "fragment"}): ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    val isValid: Boolean get() = programId != 0
    fun use() { GLES30.glUseProgram(programId) }

    fun uniform(name: String): Int = uniformCache.getOrPut(name) { GLES30.glGetUniformLocation(programId, name) }
    fun attribute(name: String): Int = GLES30.glGetAttribLocation(programId, name)

    fun setMat4(name: String, value: Mat4) {
        val loc = uniform(name)
        if (loc >= 0) GLES30.glUniformMatrix4fv(loc, 1, false, value.elements, 0)
    }
    fun setFloat(name: String, value: Float) { val l = uniform(name); if (l >= 0) GLES30.glUniform1f(l, value) }
    fun setInt(name: String, value: Int) { val l = uniform(name); if (l >= 0) GLES30.glUniform1i(l, value) }
    fun setVec2(name: String, value: Vec2) { val l = uniform(name); if (l >= 0) GLES30.glUniform2f(l, value.x, value.y) }
    fun setVec3(name: String, x: Float, y: Float, z: Float) { val l = uniform(name); if (l >= 0) GLES30.glUniform3f(l, x, y, z) }
    fun setVec4(name: String, x: Float, y: Float, z: Float, w: Float) { val l = uniform(name); if (l >= 0) GLES30.glUniform4f(l, x, y, z, w) }
    fun setColor(name: String, c: Color) = setVec4(name, c.r, c.g, c.b, c.a)
    fun setMat4Array(name: String, values: FloatArray, count: Int) {
        val l = uniform(name)
        if (l >= 0) GLES30.glUniformMatrix4fv(l, count, false, values, 0)
    }
    fun setVec2Array(name: String, values: FloatArray, count: Int) {
        val l = uniform(name)
        if (l >= 0) GLES30.glUniform2fv(l, count, values, 0)
    }
    fun setVec3Array(name: String, values: FloatArray, count: Int) {
        val l = uniform(name)
        if (l >= 0) GLES30.glUniform3fv(l, count, values, 0)
    }
    fun setFloatArray(name: String, values: FloatArray, count: Int) {
        val l = uniform(name)
        if (l >= 0) GLES30.glUniform1fv(l, count, values, 0)
    }
    fun delete() { if (programId != 0) GLES30.glDeleteProgram(programId); programId = 0; uniformCache.clear() }

    companion object { private const val TAG = "Pix2D/Shader" }
}

/** GPU texture. Textures must be created on the GL thread. */
class Texture(val width: Int, val height: Int) {
    var textureId: Int = 0
        private set
    var filterMode: FilterMode = FilterMode.LINEAR
    var wrapMode: WrapMode = WrapMode.CLAMP
    var isPremultiplied: Boolean = false
    var name: String = ""

    enum class FilterMode { NEAREST, LINEAR }
    enum class WrapMode { CLAMP, REPEAT, MIRRORED }

    fun generate(withPixels: Boolean = true): Texture {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        textureId = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, width.coerceAtLeast(1), height.coerceAtLeast(1),
            0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, if (withPixels) generateWhitePixels() else null
        )
        applyParameters()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return this
    }

    private fun generateWhitePixels(): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(width.coerceAtLeast(1) * height.coerceAtLeast(1) * 4)
            .order(ByteOrder.nativeOrder())
        repeat(width.coerceAtLeast(1) * height.coerceAtLeast(1)) { buffer.putInt(0xFFFFFFFF.toInt()) }
        buffer.position(0)
        return buffer
    }

    fun uploadPixels(pixels: ByteBuffer, w: Int = width, h: Int = height) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        pixels.position(0)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        applyParameters()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    fun uploadArgbPixels(argb: IntArray, w: Int = width, h: Int = height) {
        val buffer = ByteBuffer.allocateDirect(argb.size * 4).order(ByteOrder.nativeOrder())
        for (p in argb) {
            buffer.put((p shr 16 and 0xFF).toByte())
            buffer.put((p shr 8 and 0xFF).toByte())
            buffer.put((p and 0xFF).toByte())
            buffer.put((p ushr 24 and 0xFF).toByte())
        }
        buffer.position(0)
        uploadPixels(buffer, w, h)
    }

    fun applyParameters() {
        val minFilter = when (filterMode) { FilterMode.NEAREST -> GLES30.GL_NEAREST; FilterMode.LINEAR -> GLES30.GL_LINEAR }
        val wrap = when (wrapMode) {
            WrapMode.CLAMP -> GLES30.GL_CLAMP_TO_EDGE
            WrapMode.REPEAT -> GLES30.GL_REPEAT
            WrapMode.MIRRORED -> GLES30.GL_MIRRORED_REPEAT
        }
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, minFilter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, minFilter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
    }

    fun bind(slot: Int = 0) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + slot)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
    }

    fun unbind(slot: Int = 0) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + slot)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    fun delete() {
        if (textureId != 0) {
            val ids = intArrayOf(textureId)
            GLES30.glDeleteTextures(1, ids, 0)
            textureId = 0
        }
    }

    val aspect: Float get() = if (height == 0) 1f else width.toFloat() / height.toFloat()

    companion object {
        private var whiteTexture: Texture? = null

        fun createSolid(color: Color, size: Int = 8): Texture {
            val tex = Texture(size, size)
            tex.generate(false)
            val pixels = ByteBuffer.allocateDirect(size * size * 4).order(ByteOrder.nativeOrder())
            val r = (color.r.coerceIn(0f, 1f) * 255).toInt().toByte()
            val g = (color.g.coerceIn(0f, 1f) * 255).toInt().toByte()
            val b = (color.b.coerceIn(0f, 1f) * 255).toInt().toByte()
            val a = (color.a.coerceIn(0f, 1f) * 255).toInt().toByte()
            repeat(size * size) { pixels.put(r); pixels.put(g); pixels.put(b); pixels.put(a) }
            tex.uploadPixels(pixels)
            return tex
        }

        fun createChecker(size: Int = 64, c1: Color = Color.WHITE, c2: Color = Color(0.7f, 0.7f, 0.75f, 1f)): Texture {
            val tex = Texture(size, size)
            tex.generate(false)
            val pixels = ByteBuffer.allocateDirect(size * size * 4).order(ByteOrder.nativeOrder())
            val cell = (size / 8).coerceAtLeast(1)
            for (y in 0 until size) for (x in 0 until size) {
                val c = if ((x / cell + y / cell) % 2 == 0) c1 else c2
                pixels.put((c.r * 255).toInt().toByte())
                pixels.put((c.g * 255).toInt().toByte())
                pixels.put((c.b * 255).toInt().toByte())
                pixels.put((c.a * 255).toInt().toByte())
            }
            tex.uploadPixels(pixels)
            return tex
        }

        fun createCircle(size: Int = 64, color: Color = Color.WHITE): Texture {
            val tex = Texture(size, size)
            tex.generate(false)
            val pixels = ByteBuffer.allocateDirect(size * size * 4).order(ByteOrder.nativeOrder())
            val r = size / 2f
            for (y in 0 until size) for (x in 0 until size) {
                val dx = x - r + 0.5f; val dy = y - r + 0.5f
                val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                val a = ((r - dist).coerceIn(0f, 1f)) * color.a
                pixels.put((color.r * 255).toInt().toByte())
                pixels.put((color.g * 255).toInt().toByte())
                pixels.put((color.b * 255).toInt().toByte())
                pixels.put((a * 255).toInt().toByte())
            }
            tex.uploadPixels(pixels)
            return tex
        }

        /** 1x1 white texture used for untextured quads. */
        fun white(): Texture {
            whiteTexture?.let { if (it.textureId != 0) return it }
            val tex = createSolid(Color.WHITE, 2)
            whiteTexture = tex
            return tex
        }

        fun releaseShared() {
            whiteTexture?.delete()
            whiteTexture = null
        }
    }
}

/** Static mesh: vertex data layout descriptor + optional index buffer. */
class VertexArray {
    var vaoId: Int = 0
    var vboId: Int = 0
    var eboId: Int = 0
    var vertexCount: Int = 0
    var indexCount: Int = 0

    fun create(vertices: FloatArray, indices: IntArray?, stride: Int, layout: List<Pair<Int, Int>>, usage: Int = GLES30.GL_STATIC_DRAW): VertexArray {
        val vao = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        vaoId = vao[0]
        GLES30.glBindVertexArray(vaoId)
        val vbo = IntArray(1)
        GLES30.glGenBuffers(1, vbo, 0)
        vboId = vbo[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        val buffer = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(vertices).position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, buffer, usage)
        if (indices != null) {
            val ebo = IntArray(1)
            GLES30.glGenBuffers(1, ebo, 0)
            eboId = ebo[0]
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, eboId)
            val indexBuffer = ByteBuffer.allocateDirect(indices.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
            indexBuffer.put(indices).position(0)
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, indexBuffer, usage)
            indexCount = indices.size
        }
        var offset = 0
        for ((location, size) in layout) {
            GLES30.glEnableVertexAttribArray(location)
            GLES30.glVertexAttribPointer(location, size, GLES30.GL_FLOAT, false, stride * 4, offset * 4)
            offset += size
        }
        vertexCount = if (stride > 0) vertices.size / stride else 0
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return this
    }

    fun bind() { GLES30.glBindVertexArray(vaoId) }
    fun unbind() { GLES30.glBindVertexArray(0) }
    fun draw() { GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount) }
    fun drawIndexed() { GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0) }

    fun delete() {
        if (vaoId != 0) { val a = intArrayOf(vaoId); GLES30.glDeleteVertexArrays(1, a, 0) }
        if (vboId != 0) { val a = intArrayOf(vboId); GLES30.glDeleteBuffers(1, a, 0) }
        if (eboId != 0) { val a = intArrayOf(eboId); GLES30.glDeleteBuffers(1, a, 0) }
        vaoId = 0; vboId = 0; eboId = 0
    }
}

/** Orthographic 2D camera. */
class Camera(var viewportWidth: Float = 1080f, var viewportHeight: Float = 1920f) {
    var position: Vec2 = Vec2.ZERO
    var zoom: Float = 1f
    var orthographicSize: Float = 5f
    var rotation: Float = 0f
    var nearClip: Float = -1f
    var farClip: Float = 100f
    val aspect: Float get() = if (viewportHeight == 0f) 1f else viewportWidth / viewportHeight
    val projectionMatrix: Mat4 = Mat4()
    val viewMatrix: Mat4 = Mat4()
    var frustum: Rect = Rect()

    fun update(): Camera {
        val halfHeight = orthographicSize / zoom.coerceAtLeast(0.0001f)
        val halfWidth = halfHeight * aspect
        projectionMatrix.setOrthographic(-halfWidth, halfWidth, -halfHeight, halfHeight, nearClip, farClip)
        viewMatrix.identity()
        viewMatrix.translated(-position.x, -position.y, 0f)
        if (rotation != 0f) {
            val rot = Mat4().rotatedZ(-rotation)
            viewMatrix.multiply(rot)
        }
        frustum = Rect(position.x - halfWidth, position.y - halfHeight, halfWidth * 2f, halfHeight * 2f)
        return this
    }

    fun screenToWorld(screen: Vec2): Vec2 {
        val ndcX = (screen.x / viewportWidth) * 2f - 1f
        val ndcY = 1f - (screen.y / viewportHeight) * 2f
        val halfHeight = orthographicSize / zoom.coerceAtLeast(0.0001f)
        val halfWidth = halfHeight * aspect
        return Vec2(position.x + ndcX * halfWidth, position.y + ndcY * halfHeight)
    }

    fun worldToScreen(world: Vec2): Vec2 {
        val halfHeight = orthographicSize / zoom.coerceAtLeast(0.0001f)
        val halfWidth = halfHeight * aspect
        val ndcX = (world.x - position.x) / halfWidth
        val ndcY = (world.y - position.y) / halfHeight
        return Vec2((ndcX + 1f) / 2f * viewportWidth, (1f - (ndcY + 1f) / 2f) * viewportHeight)
    }

    fun worldUnitsPerPixel(): Float = (orthographicSize * 2f) / viewportHeight.coerceAtLeast(1f) / zoom.coerceAtLeast(0.0001f)
    fun isVisible(rect: Rect): Boolean = frustum.intersects(rect)
    fun isPointVisible(point: Vec2): Boolean = frustum.contains(point)
}

/** Offscreen render target, used by the editor viewport and post effects. */
class Framebuffer(val width: Int, val height: Int) {
    var framebufferId: Int = 0
        private set
    var colorTextureId: Int = 0
        private set
    var depthBufferId: Int = 0
        private set
    var isComplete: Boolean = false
        private set

    fun create(): Boolean {
        val fbo = IntArray(1)
        GLES30.glGenFramebuffers(1, fbo, 0)
        framebufferId = fbo[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebufferId)
        val texture = IntArray(1)
        GLES30.glGenTextures(1, texture, 0)
        colorTextureId = texture[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, colorTextureId)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, width, height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, colorTextureId, 0)
        val depth = IntArray(1)
        GLES30.glGenRenderbuffers(1, depth, 0)
        depthBufferId = depth[0]
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, depthBufferId)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, width, height)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, depthBufferId)
        isComplete = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return isComplete
    }

    fun bind() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebufferId)
        GLES30.glViewport(0, 0, width, height)
    }
    fun unbind() { GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0) }
    fun bindTexture(slot: Int = 0) { GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + slot); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, colorTextureId) }

    fun delete() {
        if (framebufferId != 0) { val a = intArrayOf(framebufferId); GLES30.glDeleteFramebuffers(1, a, 0) }
        if (colorTextureId != 0) { val a = intArrayOf(colorTextureId); GLES30.glDeleteTextures(1, a, 0) }
        if (depthBufferId != 0) { val a = intArrayOf(depthBufferId); GLES30.glDeleteRenderbuffers(1, a, 0) }
        framebufferId = 0; colorTextureId = 0; depthBufferId = 0
    }
}

/** All GLSL ES 3.0 shader sources used by the engine. */
object Shaders {
    val SPRITE_VERTEX = """
        #version 300 es
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec2 aTexCoord;
        layout(location = 2) in vec4 aColor;
        uniform mat4 uProjection;
        uniform mat4 uView;
        out vec2 vTexCoord;
        out vec4 vColor;
        void main() {
            vTexCoord = aTexCoord;
            vColor = aColor;
            gl_Position = uProjection * uView * vec4(aPosition, 1.0);
        }
    """.trimIndent()

    val SPRITE_FRAGMENT = """
        #version 300 es
        precision mediump float;
        in vec2 vTexCoord;
        in vec4 vColor;
        uniform sampler2D uTexture;
        uniform float uOpacity;
        out vec4 fragColor;
        void main() {
            vec4 texel = texture(uTexture, vTexCoord);
            fragColor = texel * vColor;
            fragColor.a *= uOpacity;
            if (fragColor.a < 0.003) discard;
        }
    """.trimIndent()

    val COLOR_VERTEX = """
        #version 300 es
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec4 aColor;
        uniform mat4 uProjection;
        uniform mat4 uView;
        out vec4 vColor;
        void main() {
            vColor = aColor;
            gl_Position = uProjection * uView * vec4(aPosition, 1.0);
        }
    """.trimIndent()

    val COLOR_FRAGMENT = """
        #version 300 es
        precision mediump float;
        in vec4 vColor;
        out vec4 fragColor;
        void main() { fragColor = vColor; }
    """.trimIndent()

    val LINE_VERTEX = COLOR_VERTEX
    val LINE_FRAGMENT = COLOR_FRAGMENT

    /** Textured UI quad with 2D screen space transform. */
    val UI_VERTEX = """
        #version 300 es
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec2 aTexCoord;
        layout(location = 2) in vec4 aColor;
        uniform mat4 uProjection;
        uniform mat4 uModel;
        out vec2 vTexCoord;
        out vec4 vColor;
        void main() {
            vTexCoord = aTexCoord;
            vColor = aColor;
            gl_Position = uProjection * uModel * vec4(aPosition, 1.0);
        }
    """.trimIndent()

    /** Full screen textured quad, used for post processing. */
    val POST_VERTEX = """
        #version 300 es
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec2 aTexCoord;
        out vec2 vTexCoord;
        void main() {
            vTexCoord = aTexCoord;
            gl_Position = vec4(aPosition.xy, 0.0, 1.0);
        }
    """.trimIndent()

    val POST_FRAGMENT = """
        #version 300 es
        precision mediump float;
        in vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform float uVignette;
        uniform float uSaturation;
        out vec4 fragColor;
        void main() {
            vec4 color = texture(uTexture, vTexCoord);
            float gray = dot(color.rgb, vec3(0.299, 0.587, 0.114));
            color.rgb = mix(vec3(gray), color.rgb, uSaturation);
            vec2 uv = vTexCoord - 0.5;
            float vignette = 1.0 - dot(uv, uv) * uVignette;
            color.rgb *= vignette;
            fragColor = color;
        }
    """.trimIndent()

    /** Blur used for bloom / light glow. */
    val BLUR_FRAGMENT = """
        #version 300 es
        precision mediump float;
        in vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uTexelSize;
        out vec4 fragColor;
        void main() {
            vec4 sum = vec4(0.0);
            sum += texture(uTexture, vTexCoord + vec2(-1.0, -1.0) * uTexelSize) * 0.0625;
            sum += texture(uTexture, vTexCoord + vec2( 0.0, -1.0) * uTexelSize) * 0.125;
            sum += texture(uTexture, vTexCoord + vec2( 1.0, -1.0) * uTexelSize) * 0.0625;
            sum += texture(uTexture, vTexCoord + vec2(-1.0,  0.0) * uTexelSize) * 0.125;
            sum += texture(uTexture, vTexCoord) * 0.25;
            sum += texture(uTexture, vTexCoord + vec2( 1.0,  0.0) * uTexelSize) * 0.125;
            sum += texture(uTexture, vTexCoord + vec2(-1.0,  1.0) * uTexelSize) * 0.0625;
            sum += texture(uTexture, vTexCoord + vec2( 0.0,  1.0) * uTexelSize) * 0.125;
            sum += texture(uTexture, vTexCoord + vec2( 1.0,  1.0) * uTexelSize) * 0.0625;
            fragColor = sum;
        }
    """.trimIndent()

    /** 2D lighting pass: up to 32 point lights with falloff and optional shadows. */
    val LIGHTING_FRAGMENT = """
        #version 300 es
        precision mediump float;
        in vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uLightPositions[32];
        uniform vec3 uLightColors[32];
        uniform float uLightRadii[32];
        uniform int uLightCount;
        uniform vec3 uAmbient;
        out vec4 fragColor;
        void main() {
            vec4 base = texture(uTexture, vTexCoord);
            vec3 lighting = uAmbient;
            for (int i = 0; i < 32; i++) {
                if (i >= uLightCount) break;
                float dist = distance(vTexCoord, uLightPositions[i]);
                float atten = clamp(1.0 - dist / uLightRadii[i], 0.0, 1.0);
                atten *= atten;
                lighting += uLightColors[i] * atten;
            }
            fragColor = vec4(base.rgb * lighting, base.a);
        }
    """.trimIndent()

    val PARTICLE_VERTEX = """
        #version 300 es
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec2 aTexCoord;
        layout(location = 2) in vec4 aColor;
        uniform mat4 uProjection;
        uniform mat4 uView;
        out vec2 vTexCoord;
        out vec4 vColor;
        void main() {
            vTexCoord = aTexCoord;
            vColor = aColor;
            gl_Position = uProjection * uView * vec4(aPosition, 1.0);
        }
    """.trimIndent()

    val PARTICLE_FRAGMENT = """
        #version 300 es
        precision mediump float;
        in vec2 vTexCoord;
        in vec4 vColor;
        out vec4 fragColor;
        void main() {
            vec2 uv = vTexCoord - 0.5;
            float d = length(uv);
            float alpha = smoothstep(0.5, 0.1, d);
            fragColor = vec4(vColor.rgb, vColor.a * alpha);
        }
    """.trimIndent()
}
