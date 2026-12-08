package com.pix2d.engine.animation

import com.pix2d.engine.math.AnimationEasing
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.MathUtils
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2
import com.pix2d.engine.renderer.Texture

/**
 * Sprite animation. A frame either samples a full texture or a sub-rect of a
 * spritesheet (uvRect in 0..1 space).
 */
data class AnimationFrame(
    val texture: Texture? = null,
    val uvRect: Rect = Rect(0f, 0f, 1f, 1f),
    val duration: Float = 0.1f,
    val offset: Vec2 = Vec2.ZERO,
    val scale: Vec2 = Vec2.ONE
)

class AnimationClip(
    val name: String,
    val frames: List<AnimationFrame>,
    val loop: Boolean = true,
    val framerate: Float = 12f
) {
    val duration: Float get() = frames.sumOf { it.duration.toDouble() }.toFloat().coerceAtLeast(0.0001f)

    fun getFrameAt(time: Float): AnimationFrame? {
        if (frames.isEmpty()) return null
        if (frames.size == 1) return frames[0]
        var t = time
        if (loop) t = MathUtils.wrap(t, 0f, duration) else t = t.coerceIn(0f, duration)
        var acc = 0f
        for (f in frames) {
            acc += f.duration
            if (t < acc) return f
        }
        return frames.last()
    }

    fun getFrameIndex(time: Float): Int {
        if (frames.isEmpty()) return 0
        var t = if (loop) MathUtils.wrap(time, 0f, duration) else time.coerceIn(0f, duration)
        var acc = 0f
        for ((i, f) in frames.withIndex()) {
            acc += f.duration
            if (t < acc) return i
        }
        return frames.size - 1
    }

    companion object {
        /** Builds a clip from a sprite sheet grid. */
        fun fromSpriteSheet(
            name: String,
            texture: Texture,
            columns: Int,
            rows: Int,
            framerate: Float = 12f,
            startIndex: Int = 0,
            frameCount: Int = columns * rows,
            loop: Boolean = true
        ): AnimationClip {
            val frames = mutableListOf<AnimationFrame>()
            val frameDuration = 1f / framerate.coerceAtLeast(0.01f)
            val w = 1f / columns.coerceAtLeast(1)
            val h = 1f / rows.coerceAtLeast(1)
            for (i in startIndex until (startIndex + frameCount)) {
                val col = i % columns
                val row = i / columns
                if (row >= rows) break
                frames.add(AnimationFrame(texture, Rect(col * w, 1f - (row + 1) * h, w, h), frameDuration))
            }
            return AnimationClip(name, frames, loop, framerate)
        }

        fun single(texture: Texture, name: String = "Default"): AnimationClip =
            AnimationClip(name, listOf(AnimationFrame(texture, duration = 1f)), true)

        /** A flip-book from separate textures. */
        fun fromTextures(name: String, textures: List<Texture>, framerate: Float = 12f, loop: Boolean = true): AnimationClip =
            AnimationClip(name, textures.map { AnimationFrame(it, duration = 1f / framerate) }, loop, framerate)
    }
}

/** A tween: drives a float 0..1 through an easing curve. */
class Tween(
    val duration: Float,
    val easing: AnimationEasing = AnimationEasing.EASE_IN_OUT,
    val delay: Float = 0f,
    val loops: Int = 1,
    val pingPong: Boolean = false,
    var onUpdate: (Float) -> Unit = {},
    var onComplete: () -> Unit = {}
) {
    var time: Float = 0f
    var currentLoop: Int = 0
    var isPlaying: Boolean = true
    var isComplete: Boolean = false
    var isReversed: Boolean = false
    val progress: Float get() = if (duration <= 0f) 1f else (time / duration).coerceIn(0f, 1f)
    val easedProgress: Float get() = if (isReversed) AnimationEasing.apply(easing, 1f - progress) else AnimationEasing.apply(easing, progress)

    fun update(dt: Float): Boolean {
        if (!isPlaying || isComplete) return isComplete
        if (delay > 0f) {
            time -= dt
            if (time < 0f) { time = 0f; return false }
        }
        time += dt
        val p = progress
        onUpdate(easedProgress)
        if (time >= duration) {
            if (pingPong && !isReversed) {
                isReversed = true
                time = duration
                return false
            }
            currentLoop++
            if (loops < 0 || currentLoop < loops) {
                isReversed = false
                time = 0f
            } else {
                isComplete = true
                isPlaying = false
                onUpdate(AnimationEasing.apply(easing, 1f))
                onComplete()
                return true
            }
        }
        return false
    }

    fun kill() { isPlaying = false; isComplete = true }
    fun play() {
        if (isComplete) { time = 0f; currentLoop = 0; isComplete = false }
        isPlaying = true
    }
    fun reset() { time = 0f; currentLoop = 0; isReversed = false; isComplete = false; isPlaying = true }

    companion object {
        fun value(from: Float, to: Float, duration: Float, easing: AnimationEasing = AnimationEasing.EASE_IN_OUT,
                  onUpdate: (Float) -> Unit = {}, onComplete: () -> Unit = {}): Tween {
            val tween = Tween(duration, easing, onComplete = onComplete)
            tween.onUpdate = { t -> onUpdate(MathUtils.lerp(from, to, t)) }
            return tween
        }
        fun vector(from: Vec2, to: Vec2, duration: Float, easing: AnimationEasing = AnimationEasing.EASE_IN_OUT,
                   onUpdate: (Vec2) -> Unit = {}, onComplete: () -> Unit = {}): Tween {
            val tween = Tween(duration, easing, onComplete = onComplete)
            tween.onUpdate = { t -> onUpdate(from.lerp(to, t)) }
            return tween
        }
        fun color(from: Color, to: Color, duration: Float, easing: AnimationEasing = AnimationEasing.EASE_IN_OUT,
                  onUpdate: (Color) -> Unit = {}, onComplete: () -> Unit = {}): Tween {
            val tween = Tween(duration, easing, onComplete = onComplete)
            tween.onUpdate = { t -> onUpdate(from.lerp(to, t)) }
            return tween
        }
    }
}

class TweenManager {
    private val tweens: MutableList<Tween> = mutableListOf()
    var isPaused: Boolean = false
    val count: Int get() = tweens.size

    fun add(tween: Tween): Tween { tweens.add(tween); return tween }
    fun play(tween: Tween): Tween = add(tween)
    fun remove(tween: Tween) { tween.kill(); tweens.remove(tween) }
    fun killAll() { tweens.forEach { it.kill() }; tweens.clear() }
    fun pause() { isPaused = true }
    fun resume() { isPaused = false }

    fun update(dt: Float) {
        if (isPaused) return
        val iterator = tweens.iterator()
        while (iterator.hasNext()) {
            val tween = iterator.next()
            if (tween.update(dt)) iterator.remove()
        }
    }

    fun value(from: Float, to: Float, duration: Float, easing: AnimationEasing = AnimationEasing.EASE_IN_OUT,
              onUpdate: (Float) -> Unit = {}, onComplete: () -> Unit = {}): Tween =
        add(Tween.value(from, to, duration, easing, onUpdate, onComplete))

    fun vector(from: Vec2, to: Vec2, duration: Float, easing: AnimationEasing = AnimationEasing.EASE_IN_OUT,
               onUpdate: (Vec2) -> Unit = {}, onComplete: () -> Unit = {}): Tween =
        add(Tween.vector(from, to, duration, easing, onUpdate, onComplete))

    fun color(from: Color, to: Color, duration: Float, easing: AnimationEasing = AnimationEasing.EASE_IN_OUT,
              onUpdate: (Color) -> Unit = {}, onComplete: () -> Unit = {}): Tween =
        add(Tween.color(from, to, duration, easing, onUpdate, onComplete))

    /** Sequence helper: plays tweens one after another. */
    fun sequence(vararg tweens: Tween, onComplete: () -> Unit = {}) {
        playSequence(tweens.toList(), onComplete)
    }

    private fun playSequence(list: List<Tween>, onComplete: () -> Unit) {
        if (list.isEmpty()) { onComplete(); return }
        val current = list[0]
        val rest = list.drop(1)
        current.onUpdate = current.onUpdate
        val wrapper = Tween(current.duration, onComplete = {
            playSequence(rest, onComplete)
        })
        wrapper.onUpdate = { t -> current.onUpdate(t) }
        add(wrapper)
    }
}

/** Convenience class for keeping frame state separate from the Animator component. */
class SpriteAnimator {
    val clips: MutableMap<String, AnimationClip> = LinkedHashMap()
    var currentClip: AnimationClip? = null
    var currentFrame: AnimationFrame? = null
    var time: Float = 0f
    var speed: Float = 1f
    var isPlaying: Boolean = false
    var onAnimationEnd: (() -> Unit)? = null

    fun addClip(clip: AnimationClip) { clips[clip.name] = clip }
    fun hasClip(name: String): Boolean = clips.containsKey(name)

    fun play(name: String) {
        val clip = clips[name] ?: return
        if (currentClip === clip && isPlaying) return
        currentClip = clip
        time = 0f
        isPlaying = true
        currentFrame = clip.getFrameAt(0f)
    }
    fun stop() { isPlaying = false }
    fun pause() { isPlaying = false }
    fun resume() { isPlaying = true }

    fun update(dt: Float): AnimationFrame? {
        if (!isPlaying) return currentFrame
        val clip = currentClip ?: return currentFrame
        time += dt * speed
        if (time >= clip.duration) {
            if (clip.loop) {
                time %= clip.duration
            } else {
                isPlaying = false
                onAnimationEnd?.invoke()
            }
        }
        currentFrame = clip.getFrameAt(time)
        return currentFrame
    }
}
