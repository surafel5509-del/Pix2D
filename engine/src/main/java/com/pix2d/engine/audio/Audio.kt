package com.pix2d.engine.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.SoundPool
import com.pix2d.engine.math.MathUtils
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** PCM audio data with optional WAV encode / decode. */
class AudioClip(
    val name: String,
    val samples: ShortArray,
    val sampleRate: Int = 44100,
    val channels: Int = 1
) {
    val frameCount: Int get() = if (channels <= 0) samples.size else samples.size / channels
    val duration: Float get() = frameCount.toFloat() / sampleRate.toFloat()
    val byteSize: Int get() = samples.size * 2

    fun toByteArray(): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) buffer.putShort(s)
        return bytes
    }

    /** Encodes 16-bit PCM WAV. */
    fun toWav(): ByteArray {
        val data = toByteArray()
        val totalSize = 36 + data.size
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(totalSize)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1) // PCM
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(sampleRate * channels * 2)
        header.putShort((channels * 2).toShort())
        header.putShort(16)
        header.put("data".toByteArray())
        header.putInt(data.size)
        val out = ByteBuffer.allocate(44 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        out.put(header.array())
        out.put(data)
        return out.array()
    }

    fun saveToFile(file: File) { file.writeBytes(toWav()) }

    fun withVolume(volume: Float): AudioClip {
        val out = ShortArray(samples.size)
        for (i in samples.indices) out[i] = (samples[i] * volume.coerceIn(0f, 4f)).toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        return AudioClip(name, out, sampleRate, channels)
    }

    companion object {
        fun fromWav(name: String, bytes: ByteArray): AudioClip? {
            return try {
                val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                if (bytes.size < 44) return null
                val riff = ByteArray(4); buffer.get(riff)
                if (String(riff) != "RIFF") return null
                buffer.getInt() // size
                val wave = ByteArray(4); buffer.get(wave)
                if (String(wave) != "WAVE") return null
                var channels = 1
                var sampleRate = 44100
                var bitsPerSample = 16
                var dataOffset = -1
                var dataSize = 0
                while (buffer.remaining() >= 8) {
                    val chunkId = ByteArray(4); buffer.get(chunkId)
                    val chunkSize = buffer.getInt()
                    val id = String(chunkId)
                    if (id == "fmt ") {
                        buffer.getShort() // audio format
                        channels = buffer.getShort().toInt()
                        sampleRate = buffer.getInt()
                        buffer.getInt() // byte rate
                        buffer.getShort() // block align
                        bitsPerSample = buffer.getShort().toInt()
                        if (chunkSize > 16) buffer.position(buffer.position() + chunkSize - 16)
                    } else if (id == "data") {
                        dataOffset = buffer.position()
                        dataSize = chunkSize
                        break
                    } else {
                        buffer.position(buffer.position() + chunkSize)
                    }
                }
                if (dataOffset < 0 || bitsPerSample != 16) return null
                val count = (dataSize / 2).coerceAtMost(buffer.remaining() / 2)
                val samples = ShortArray(count)
                for (i in 0 until count) samples[i] = buffer.getShort(dataOffset + i * 2)
                AudioClip(name, samples, sampleRate, channels)
            } catch (e: Exception) { null }
        }

        fun silence(name: String, duration: Float, sampleRate: Int = 44100) =
            AudioClip(name, ShortArray((duration * sampleRate).toInt()), sampleRate)

        fun tone(name: String, frequency: Float, duration: Float, volume: Float = 0.5f, sampleRate: Int = 44100): AudioClip {
            val count = (sampleRate * duration).toInt()
            val samples = ShortArray(count)
            val attack = (count * 0.02f).toInt().coerceAtLeast(1)
            val release = (count * 0.35f).toInt().coerceAtLeast(1)
            for (i in 0 until count) {
                val t = i.toFloat() / sampleRate
                var envelope = 1f
                if (i < attack) envelope = i.toFloat() / attack
                else if (i > count - release) envelope = ((count - i).toFloat() / release).coerceIn(0f, 1f)
                val wave = sin(2.0 * PI * frequency * t).toFloat()
                samples[i] = (wave * volume * envelope * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            return AudioClip(name, samples, sampleRate)
        }

        fun sweep(name: String, fromFreq: Float, toFreq: Float, duration: Float, volume: Float = 0.5f): AudioClip {
            val sampleRate = 44100
            val count = (sampleRate * duration).toInt()
            val samples = ShortArray(count)
            var phase = 0.0
            for (i in 0 until count) {
                val t = i.toFloat() / count
                val freq = MathUtils.lerp(fromFreq, toFreq, t)
                phase += 2.0 * PI * freq / sampleRate
                val envelope = (1f - t) * 0.6f + 0.4f
                samples[i] = (sin(phase) * volume * envelope * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            return AudioClip(name, samples, sampleRate)
        }

        fun noise(name: String, duration: Float, volume: Float = 0.3f): AudioClip {
            val sampleRate = 44100
            val count = (sampleRate * duration).toInt()
            val samples = ShortArray(count)
            val random = kotlin.random.Random(System.nanoTime())
            for (i in 0 until count) {
                val t = i.toFloat() / count
                val envelope = 1f - t
                val value = (random.nextFloat() * 2f - 1f) * volume * envelope
                samples[i] = (value * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            return AudioClip(name, samples, sampleRate)
        }

        /** Metallic square-wave blip, good for retro coin pickups. */
        fun square(name: String, frequency: Float, duration: Float, volume: Float = 0.4f): AudioClip {
            val sampleRate = 44100
            val count = (sampleRate * duration).toInt()
            val samples = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toFloat() / sampleRate
                val phase = (t * frequency) % 1f
                val envelope = 1f - (i.toFloat() / count)
                val value = if (phase < 0.5f) 1f else -1f
                samples[i] = (value * volume * envelope * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            return AudioClip(name, samples, sampleRate)
        }
    }
}

/** SoundPool based SFX plus a streaming AudioTrack for music. */
class AudioEngine(private val context: Context) {
    private val clips = LinkedHashMap<String, AudioClip>()
    private val soundIds = HashMap<String, Int>()
    private val loadedNames = HashSet<String>()
    private var soundPool: SoundPool? = null
    private var musicTrack: AudioTrack? = null
    private var musicThread: Thread? = null
    private var currentMusic: String? = null
    private var isMusicPlaying = false
    private var isInitialized = false

    var masterVolume: Float = 1f
        set(value) { field = value; runCatching { musicTrack?.setVolume(musicVolume * value) } }
    var musicVolume: Float = 0.7f
        set(value) { field = value; runCatching { musicTrack?.setVolume(value * masterVolume) } }
    var sfxVolume: Float = 1f
    var isMuted: Boolean = false

    fun init() {
        if (isInitialized) return
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(24)
            .setAudioAttributes(attributes)
            .build()
        soundPool?.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) loadedNames.add(sampleId.toString())
        }
        isInitialized = true
    }

    fun loadClip(clip: AudioClip) {
        clips[clip.name] = clip
        if (clip.byteSize > 0) {
            val bytes = clip.toByteArray()
            val file = writeTempWav(clip.name, bytes)
            val pool = soundPool
            val id = if (file != null && pool != null) pool.load(file.absolutePath, 1) else 0
            if (id != 0) soundIds[clip.name] = id
        }
    }

    private fun writeTempWav(name: String, bytes: ByteArray): File? = try {
        val dir = File(context.cacheDir, "audio")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "${name.replace(Regex("[^A-Za-z0-9_-]"), "_")}_${bytes.size}.wav")
        if (!file.exists()) file.writeBytes(bytes)
        file
    } catch (e: Exception) { null }

    fun loadClipFromFile(name: String, file: File): Boolean {
        return try {
            val clip = AudioClip.fromWav(name, file.readBytes()) ?: return false
            loadClip(clip); true
        } catch (e: Exception) { false }
    }

    fun generateTone(name: String, frequency: Float, duration: Float, volume: Float = 0.5f) =
        loadClip(AudioClip.tone(name, frequency, duration, volume))
    fun generateNoise(name: String, duration: Float, volume: Float = 0.3f) =
        loadClip(AudioClip.noise(name, duration, volume))
    fun generateBlip(name: String, frequency: Float, duration: Float = 0.08f) =
        loadClip(AudioClip.square(name, frequency, duration, 0.35f))

    fun hasClip(name: String) = clips.containsKey(name)

    fun playSfx(name: String, volume: Float = 1f, pitch: Float = 1f, loop: Boolean = false) {
        if (isMuted) return
        val id = soundIds[name] ?: return
        val v = (volume * sfxVolume * masterVolume).coerceIn(0f, 1f)
        soundPool?.play(id, v, v, 1, if (loop) -1 else 0, pitch.coerceIn(0.5f, 2f))
    }

    fun stopAllSfx() { soundPool?.autoPause() }

    fun playMusic(name: String, loop: Boolean = true) {
        val clip = clips[name] ?: return
        stopMusic()
        currentMusic = name
        isMusicPlaying = true
        musicThread = Thread {
            try {
                val minBuffer = AudioTrack.getMinBufferSize(
                    clip.sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(clip.sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(maxOf(minBuffer, 8192))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                musicTrack = track
                track.setVolume(musicVolume * masterVolume)
                track.play()
                val data = clip.toByteArray()
                while (isMusicPlaying) {
                    var offset = 0
                    while (offset < data.size && isMusicPlaying) {
                        val written = track.write(data, offset, minOf(4096, data.size - offset))
                        if (written <= 0) break
                        offset += written
                    }
                    if (!loop) break
                }
                track.stop()
            } catch (e: Exception) {
                android.util.Log.e("Pix2D/Audio", "Music playback failed: ${e.message}")
            }
        }.also { it.isDaemon = true; it.start() }
    }

    fun stopMusic() {
        isMusicPlaying = false
        currentMusic = null
        try { musicTrack?.pause(); musicTrack?.flush(); musicTrack?.stop(); musicTrack?.release() } catch (e: Exception) { }
        musicTrack = null
        musicThread?.interrupt()
        musicThread = null
    }

    fun pauseMusic() { try { musicTrack?.pause() } catch (e: Exception) {} }
    fun resumeMusic() { try { musicTrack?.play() } catch (e: Exception) {} }
    fun applyMusicVolume(v: Float) { musicVolume = v }
    fun applyMasterVolume(v: Float) { masterVolume = v }
    fun getCurrentMusic(): String? = currentMusic

    suspend fun withAudioManager(block: (AudioManager) -> Unit) {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        block(manager)
    }

    fun dispose() {
        stopMusic()
        soundIds.values.forEach { soundPool?.unload(it) }
        soundIds.clear()
        clips.clear()
        soundPool?.release()
        soundPool = null
        isInitialized = false
    }
}
