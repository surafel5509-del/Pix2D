package com.pix2d.engine.math

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** 2D vector. All engine transforms use a Y-up coordinate space (like Unity). */
data class Vec2(var x: Float = 0f, var y: Float = 0f) {
    operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)
    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
    operator fun times(s: Float) = Vec2(x * s, y * s)
    operator fun times(o: Vec2) = Vec2(x * o.x, y * o.y)
    operator fun div(s: Float) = Vec2(if (s == 0f) 0f else x / s, if (s == 0f) 0f else y / s)
    operator fun div(o: Vec2) = Vec2(if (o.x == 0f) 0f else x / o.x, if (o.y == 0f) 0f else y / o.y)
    operator fun unaryMinus() = Vec2(-x, -y)

    fun length(): Float = sqrt(x * x + y * y)
    fun squaredLength(): Float = x * x + y * y
    fun normalized(): Vec2 {
        val l = length()
        return if (l > 0.000001f) Vec2(x / l, y / l) else Vec2(0f, 0f)
    }
    fun dot(o: Vec2): Float = x * o.x + y * o.y
    fun cross(o: Vec2): Float = x * o.y - y * o.x
    fun distance(o: Vec2): Float = (this - o).length()
    fun distanceSquared(o: Vec2): Float = (this - o).squaredLength()
    fun rotate(degrees: Float): Vec2 {
        val r = Math.toRadians(degrees.toDouble())
        val c = cos(r).toFloat(); val s = sin(r).toFloat()
        return Vec2(x * c - y * s, x * s + y * c)
    }
    fun angleDegrees(): Float = MathUtils.radToDeg(atan2(y, x))
    fun lerp(to: Vec2, t: Float): Vec2 = Vec2(x + (to.x - x) * t, y + (to.y - y) * t)
    fun clamp(minV: Vec2, maxV: Vec2): Vec2 = Vec2(x.coerceIn(minV.x, maxV.x), y.coerceIn(minV.y, maxV.y))
    fun abs(): Vec2 = Vec2(abs(x), abs(y))
    fun perpendicular(): Vec2 = Vec2(-y, x)
    fun toVec3(z: Float = 0f): Vec3 = Vec3(x, y, z)
    fun isZero(): Boolean = abs(x) < 0.000001f && abs(y) < 0.000001f
    fun copyVec(): Vec2 = Vec2(x, y)

    companion object {
        val ZERO = Vec2(0f, 0f)
        val ONE = Vec2(1f, 1f)
        val HALF = Vec2(0.5f, 0.5f)
        val UP = Vec2(0f, 1f)
        val DOWN = Vec2(0f, -1f)
        val LEFT = Vec2(-1f, 0f)
        val RIGHT = Vec2(1f, 0f)
        fun fromAngle(degrees: Float, length: Float = 1f): Vec2 {
            val r = Math.toRadians(degrees.toDouble())
            return Vec2(cos(r).toFloat() * length, sin(r).toFloat() * length)
        }
        fun lerp(a: Vec2, b: Vec2, t: Float): Vec2 = a.lerp(b, t)
        fun distance(a: Vec2, b: Vec2): Float = a.distance(b)
        fun min(a: Vec2, b: Vec2): Vec2 = Vec2(min(a.x, b.x), min(a.y, b.y))
        fun max(a: Vec2, b: Vec2): Vec2 = Vec2(max(a.x, b.x), max(a.y, b.y))
    }
}

data class Vec3(var x: Float = 0f, var y: Float = 0f, var z: Float = 0f) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)
    fun length(): Float = sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 { val l = length(); return if (l > 0f) Vec3(x / l, y / l, z / l) else Vec3(0f, 0f, 0f) }
    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    companion object { val ZERO = Vec3(0f, 0f, 0f); val ONE = Vec3(1f, 1f, 1f) }
}

/** Axis aligned rectangle. Origin is bottom-left in world space. */
data class Rect(var x: Float = 0f, var y: Float = 0f, var width: Float = 0f, var height: Float = 0f) {
    val left get() = x
    val right get() = x + width
    val bottom get() = y
    val top get() = y + height
    val center: Vec2 get() = Vec2(x + width * 0.5f, y + height * 0.5f)
    val size: Vec2 get() = Vec2(width, height)

    fun contains(p: Vec2): Boolean = p.x >= x && p.x <= right && p.y >= y && p.y <= top
    fun intersects(o: Rect): Boolean = !(right < o.left || left > o.right || top < o.bottom || bottom > o.top)
    fun containsRect(o: Rect): Boolean = o.left >= left && o.right <= right && o.bottom >= bottom && o.top <= top
    fun expand(amount: Float): Rect = Rect(x - amount, y - amount, width + amount * 2f, height + amount * 2f)
    fun grow(size: Vec2): Rect = Rect(x - size.x / 2f, y - size.y / 2f, width + size.x, height + size.y)
    fun worldCorners(): List<Vec2> = listOf(Vec2(left, bottom), Vec2(right, bottom), Vec2(right, top), Vec2(left, top))

    companion object {
        fun fromCenter(c: Vec2, size: Vec2) = Rect(c.x - size.x / 2f, c.y - size.y / 2f, size.x, size.y)
        fun fromMinMax(minV: Vec2, maxV: Vec2) = Rect(minV.x, minV.y, maxV.x - minV.x, maxV.y - minV.y)
        fun union(a: Rect, b: Rect): Rect {
            val minX = min(a.left, b.left); val minY = min(a.bottom, b.bottom)
            val maxX = max(a.right, b.right); val maxY = max(a.top, b.top)
            return Rect(minX, minY, maxX - minX, maxY - minY)
        }
    }
}

/** RGBA color, components in the 0..1 range. */
data class Color(var r: Float = 1f, var g: Float = 1f, var b: Float = 1f, var a: Float = 1f) {
    fun toInt(): Int {
        val ri = (r.coerceIn(0f, 1f) * 255f).toInt()
        val gi = (g.coerceIn(0f, 1f) * 255f).toInt()
        val bi = (b.coerceIn(0f, 1f) * 255f).toInt()
        val ai = (a.coerceIn(0f, 1f) * 255f).toInt()
        return (ai shl 24) or (ri shl 16) or (gi shl 8) or bi
    }
    fun withAlpha(alpha: Float): Color = Color(r, g, b, alpha)
    fun multiplied(o: Color): Color = Color(r * o.r, g * o.g, b * o.b, a * o.a)
    fun lerp(to: Color, t: Float): Color = Color(
        MathUtils.lerp(r, to.r, t), MathUtils.lerp(g, to.g, t),
        MathUtils.lerp(b, to.b, t), MathUtils.lerp(a, to.a, t)
    )
    fun toHex(): String = String.format("#%02X%02X%02X%02X",
        (r.coerceIn(0f, 1f) * 255).toInt(), (g.coerceIn(0f, 1f) * 255).toInt(),
        (b.coerceIn(0f, 1f) * 255).toInt(), (a.coerceIn(0f, 1f) * 255).toInt())

    companion object {
        val WHITE = Color(1f, 1f, 1f, 1f)
        val BLACK = Color(0f, 0f, 0f, 1f)
        val CLEAR = Color(0f, 0f, 0f, 0f)
        val RED = Color(1f, 0f, 0f, 1f)
        val GREEN = Color(0f, 1f, 0f, 1f)
        val BLUE = Color(0f, 0f, 1f, 1f)
        val YELLOW = Color(1f, 1f, 0f, 1f)
        val CYAN = Color(0f, 1f, 1f, 1f)
        val MAGENTA = Color(1f, 0f, 1f, 1f)
        val ORANGE = Color(1f, 0.55f, 0.1f, 1f)
        val GRAY = Color(0.5f, 0.5f, 0.5f, 1f)
        val TRANSPARENT = CLEAR

        fun fromHex(hex: String): Color {
            var h = hex.trim().removePrefix("#")
            if (h.length == 6) h += "FF"
            if (h.length != 8) return WHITE
            return try {
                val v = h.toLong(16)
                Color(
                    ((v shr 24) and 0xFF) / 255f,
                    ((v shr 16) and 0xFF) / 255f,
                    ((v shr 8) and 0xFF) / 255f,
                    (v and 0xFF) / 255f
                )
            } catch (e: NumberFormatException) { WHITE }
        }
        fun fromInt(argb: Int): Color = Color(
            ((argb shr 16) and 0xFF) / 255f,
            ((argb shr 8) and 0xFF) / 255f,
            (argb and 0xFF) / 255f,
            ((argb ushr 24) and 0xFF) / 255f
        )
        fun lerp(a: Color, b: Color, t: Float): Color = a.lerp(b, t)
    }
}

/**
 * Column-major 4x4 matrix, the same memory layout OpenGL expects.
 * elements[column * 4 + row]
 */
class Mat4 {
    val elements: FloatArray = FloatArray(16)

    init { identity() }

    fun identity(): Mat4 {
        elements.fill(0f)
        elements[0] = 1f; elements[5] = 1f; elements[10] = 1f; elements[15] = 1f
        return this
    }

    fun set(other: Mat4): Mat4 { other.elements.copyInto(elements); return this }

    fun copy(): Mat4 = Mat4().set(this)

    fun setOrthographic(left: Float, right: Float, bottom: Float, top: Float, near: Float, far: Float): Mat4 {
        identity()
        elements[0] = 2f / (right - left)
        elements[5] = 2f / (top - bottom)
        elements[10] = -2f / (far - near)
        elements[12] = -(right + left) / (right - left)
        elements[13] = -(top + bottom) / (top - bottom)
        elements[14] = -(far + near) / (far - near)
        return this
    }

    fun setPerspective(fovYDegrees: Float, aspect: Float, near: Float, far: Float): Mat4 {
        identity()
        val f = 1f / kotlin.math.tan(Math.toRadians(fovYDegrees.toDouble()) / 2.0).toFloat()
        elements[0] = f / aspect
        elements[5] = f
        elements[10] = (far + near) / (near - far)
        elements[11] = -1f
        elements[14] = 2f * far * near / (near - far)
        return this
    }

    /** Returns this * other (apply other first). */
    fun multiply(other: Mat4): Mat4 {
        val out = FloatArray(16)
        for (col in 0 until 4) {
            for (row in 0 until 4) {
                var sum = 0f
                for (k in 0 until 4) {
                    sum += elements[k * 4 + row] * other.elements[col * 4 + k]
                }
                out[col * 4 + row] = sum
            }
        }
        out.copyInto(elements)
        return this
    }

    fun translated(x: Float, y: Float, z: Float): Mat4 {
        val m = Mat4()
        m.elements[12] = x; m.elements[13] = y; m.elements[14] = z
        return multiply(m)
    }

    fun scaled(x: Float, y: Float, z: Float): Mat4 {
        val m = Mat4()
        m.elements[0] = x; m.elements[5] = y; m.elements[10] = z
        return multiply(m)
    }

    fun rotatedZ(degrees: Float): Mat4 {
        val r = Math.toRadians(degrees.toDouble())
        val c = cos(r).toFloat(); val s = sin(r).toFloat()
        val m = Mat4()
        m.elements[0] = c; m.elements[1] = s
        m.elements[4] = -s; m.elements[5] = c
        return multiply(m)
    }

    fun transformPoint(p: Vec2): Vec2 = Vec2(
        elements[0] * p.x + elements[4] * p.y + elements[12],
        elements[1] * p.x + elements[5] * p.y + elements[13]
    )

    fun transformDirection(d: Vec2): Vec2 = Vec2(
        elements[0] * d.x + elements[4] * d.y,
        elements[1] * d.x + elements[5] * d.y
    )

    companion object {
        fun createTranslation(x: Float, y: Float): Mat4 = Mat4().translated(x, y, 0f)
        fun createScale(x: Float, y: Float): Mat4 = Mat4().scaled(x, y, 1f)
        fun createRotation(degrees: Float): Mat4 = Mat4().rotatedZ(degrees)
        fun createTRS(position: Vec2, rotationDegrees: Float, scale: Vec2): Mat4 =
            Mat4().translated(position.x, position.y, 0f).rotatedZ(rotationDegrees).scaled(scale.x, scale.y, 1f)
        fun createOrthographic(width: Float, height: Float): Mat4 {
            val hw = width / 2f; val hh = height / 2f
            return Mat4().setOrthographic(-hw, hw, -hh, hh, -1f, 1f)
        }
        fun identityMatrix(): Mat4 = Mat4()
    }
}

object MathUtils {
    const val PI = Math.PI.toFloat()
    const val TWO_PI = (Math.PI * 2.0).toFloat()
    const val DEG_TO_RAD = (Math.PI / 180.0).toFloat()
    const val RAD_TO_DEG = (180.0 / Math.PI).toFloat()

    fun clamp(value: Float, minValue: Float, maxValue: Float): Float = value.coerceIn(minValue, maxValue)
    fun clamp01(value: Float): Float = value.coerceIn(0f, 1f)
    fun clamp(value: Int, minValue: Int, maxValue: Int): Int = value.coerceIn(minValue, maxValue)
    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
    fun lerpUnclamped(a: Float, b: Float, t: Float): Float = a + (b - a) * t
    fun inverseLerp(a: Float, b: Float, v: Float): Float = if (a == b) 0f else clamp01((v - a) / (b - a))
    fun remap(v: Float, inMin: Float, inMax: Float, outMin: Float, outMax: Float): Float =
        lerp(outMin, outMax, inverseLerp(inMin, inMax, v))
    fun smoothStep(t: Float): Float { val x = clamp01(t); return x * x * (3f - 2f * x) }
    fun smootherStep(t: Float): Float { val x = clamp01(t); return x * x * x * (x * (x * 6f - 15f) + 10f) }

    fun random(): Float = kotlin.random.Random.nextFloat()
    fun random(minValue: Float, maxValue: Float): Float = minValue + random() * (maxValue - minValue)
    fun randomInt(minValue: Int, maxValue: Int): Int =
        if (maxValue <= minValue) minValue else kotlin.random.Random.nextInt(minValue, maxValue + 1)
    fun randomDirection(): Vec2 = Vec2.fromAngle(random(0f, 360f))
    fun randomPointInCircle(radius: Float): Vec2 = Vec2.fromAngle(random(0f, 360f), radius * sqrt(random()))
    fun chance(probability: Float): Boolean = random() < probability

    fun degToRad(degrees: Float): Float = degrees * DEG_TO_RAD
    fun radToDeg(radians: Float): Float = radians * RAD_TO_DEG

    fun angleLerp(from: Float, to: Float, t: Float): Float {
        var diff = (to - from) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return from + diff * t
    }
    fun angleDifference(from: Float, to: Float): Float {
        var diff = (to - from) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return diff
    }

    fun snap(value: Float, step: Float): Float = if (step <= 0f) value else kotlin.math.round(value / step) * step
    fun snap(v: Vec2, step: Float): Vec2 = Vec2(snap(v.x, step), snap(v.y, step))
    fun sign(value: Float): Float = if (value > 0f) 1f else if (value < 0f) -1f else 0f
    fun approximately(a: Float, b: Float, epsilon: Float = 0.0001f): Boolean = abs(a - b) <= epsilon
    fun wrap(value: Float, minValue: Float, maxValue: Float): Float {
        val range = maxValue - minValue
        if (range <= 0f) return minValue
        var v = (value - minValue) % range
        if (v < 0f) v += range
        return v + minValue
    }
    fun moveTowards(current: Float, target: Float, maxDelta: Float): Float {
        val diff = target - current
        return if (abs(diff) <= maxDelta) target else current + sign(diff) * maxDelta
    }
    fun moveTowards(current: Vec2, target: Vec2, maxDelta: Float): Vec2 {
        val diff = target - current
        val dist = diff.length()
        return if (dist <= maxDelta || dist == 0f) target else current + diff / dist * maxDelta
    }
    fun pointInPolygon(point: Vec2, polygon: List<Vec2>): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val a = polygon[i]; val b = polygon[j]
            if ((a.y > point.y) != (b.y > point.y) &&
                point.x < (b.x - a.x) * (point.y - a.y) / (b.y - a.y) + a.x) inside = !inside
            j = i
        }
        return inside
    }
    fun distanceToLineSegment(p: Vec2, a: Vec2, b: Vec2): Float {
        val ab = b - a
        val lengthSq = ab.squaredLength()
        if (lengthSq < 0.000001f) return p.distance(a)
        val t = clamp01((p - a).dot(ab) / lengthSq)
        return p.distance(a + ab * t)
    }
    fun closestPointOnSegment(p: Vec2, a: Vec2, b: Vec2): Vec2 {
        val ab = b - a
        val lengthSq = ab.squaredLength()
        if (lengthSq < 0.000001f) return a
        val t = clamp01((p - a).dot(ab) / lengthSq)
        return a + ab * t
    }
    fun circleIntersectsRect(center: Vec2, radius: Float, rect: Rect): Boolean {
        val closestX = center.x.coerceIn(rect.left, rect.right)
        val closestY = center.y.coerceIn(rect.bottom, rect.top)
        val dx = center.x - closestX; val dy = center.y - closestY
        return dx * dx + dy * dy <= radius * radius
    }
    fun easeInOutCubic(t: Float): Float =
        if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3f) / 2f
    fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f; val c3 = c1 + 1f
        return 1f + c3 * (t - 1f) * (t - 1f) * (t - 1f) + c1 * (t - 1f) * (t - 1f)
    }
}

/** Easing curves usable from tweens, UI and the editor. */
enum class AnimationEasing {
    LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT, EASE_IN_QUAD, EASE_OUT_QUAD,
    EASE_IN_CUBIC, EASE_OUT_CUBIC, EASE_IN_OUT_CUBIC, BOUNCE, ELASTIC, BACK_OUT, SPRING;

    companion object {
        fun apply(easing: AnimationEasing, t: Float): Float {
            val x = t.coerceIn(0f, 1f)
            return when (easing) {
                LINEAR -> x
                EASE_IN -> x * x
                EASE_OUT -> 1f - (1f - x) * (1f - x)
                EASE_IN_OUT -> if (x < 0.5f) 2f * x * x else 1f - (-2f * x + 2f).pow(2f) / 2f
                EASE_IN_QUAD -> x * x
                EASE_OUT_QUAD -> 1f - (1f - x) * (1f - x)
                EASE_IN_CUBIC -> x * x * x
                EASE_OUT_CUBIC -> 1f - (1f - x).pow(3f)
                EASE_IN_OUT_CUBIC -> if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3f) / 2f
                BOUNCE -> {
                    val n1 = 7.5625f
                    val d1 = 2.75f
                    var v = x
                    val result: Float = when {
                        v < 1f / d1 -> n1 * v * v
                        else -> {
                            if (v < 2f / d1) { v -= 1.5f / d1; n1 * v * v + 0.75f }
                            else if (v < 2.5f / d1) { v -= 2.25f / d1; n1 * v * v + 0.9375f }
                            else { v -= 2.625f / d1; n1 * v * v + 0.984375f }
                        }
                    }
                    result
                }
                ELASTIC -> {
                    val c4 = MathUtils.TWO_PI / 3f
                    when {
                        x <= 0f -> 0f
                        x >= 1f -> 1f
                        else -> 2f.pow(-10f * x) * sin((x * 10f - 0.75f) * c4) + 1f
                    }
                }
                BACK_OUT -> {
                    val c1 = 1.70158f; val c3 = c1 + 1f
                    1f + c3 * (x - 1f).pow(3f) + c1 * (x - 1f).pow(2f)
                }
                SPRING -> 1f - cos(x * MathUtils.PI * 3.5f) * (1f - x).pow(2f)
            }
        }
    }
}
