package com.pix2d.engine.assets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.pix2d.engine.utils.Logger
import java.io.File

/**
 * The starter content that ships inside the APK (`engine/src/main/assets/library`).
 *
 * Games you create would otherwise start with no art or sound at all, so Pix2D
 * carries a small, coherent pixel-art set: characters, creatures, pickups, a 16
 * tile terrain sheet, plus seven sound effects and a music loop. Templates copy
 * what they need into the project folder, and the Maker's asset browser can
 * import from the library at any time.
 */
object AssetLibrary {

    const val ROOT = "library"

    data class Item(
        val name: String,
        val relativePath: String,
        val category: Category,
        val pixelWidth: Int = 0,
        val pixelHeight: Int = 0
    ) {
        enum class Category(val folder: String, val label: String) {
            SPRITE("Sprites", "Sprites"),
            AUDIO("Audio", "Audio")
        }

        val displayName: String get() = name.substringBeforeLast('.')
        val enginePath: String get() = relativePath  // e.g. "Sprites/hero.png"
    }

    /** Everything available to projects, newest categories first. */
    val items: List<Item> by lazy {
        listOf(
            Item("hero.png", "Sprites/hero.png", Item.Category.SPRITE, 64, 16),
            Item("slime.png", "Sprites/slime.png", Item.Category.SPRITE, 32, 16),
            Item("coin.png", "Sprites/coin.png", Item.Category.SPRITE, 32, 8),
            Item("bullet.png", "Sprites/bullet.png", Item.Category.SPRITE, 8, 8),
            Item("spark.png", "Sprites/spark.png", Item.Category.SPRITE, 8, 8),
            Item("heart.png", "Sprites/heart.png", Item.Category.SPRITE, 11, 10),
            Item("tileset.png", "Sprites/tileset.png", Item.Category.SPRITE, 128, 32),
            Item("background.png", "Sprites/background.png", Item.Category.SPRITE, 64, 64),
            Item("white.png", "Sprites/white.png", Item.Category.SPRITE, 4, 4),
            Item("jump.wav", "Audio/jump.wav", Item.Category.AUDIO),
            Item("coin.wav", "Audio/coin.wav", Item.Category.AUDIO),
            Item("hit.wav", "Audio/hit.wav", Item.Category.AUDIO),
            Item("land.wav", "Audio/land.wav", Item.Category.AUDIO),
            Item("laser.wav", "Audio/laser.wav", Item.Category.AUDIO),
            Item("explosion.wav", "Audio/explosion.wav", Item.Category.AUDIO),
            Item("powerup.wav", "Audio/powerup.wav", Item.Category.AUDIO),
            Item("music_loop.wav", "Audio/music_loop.wav", Item.Category.AUDIO)
        )
    }

    fun sprites(): List<Item> = items.filter { it.category == Item.Category.SPRITE }
    fun sounds(): List<Item> = items.filter { it.category == Item.Category.AUDIO }

    /** Copies one library item into [projectRoot]/<Category>/<name>. */
    fun install(context: Context, projectRoot: File, item: Item, targetName: String = item.name): String? {
        return try {
            val folder = File(projectRoot, item.category.folder)
            if (!folder.exists() && !folder.mkdirs()) return null
            val target = File(folder, targetName)
            context.assets.open("$ROOT/${item.relativePath}").use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            "${item.category.folder}/${target.name}"
        } catch (e: Exception) {
            Logger.e("Asset library import failed for ${item.relativePath}", e)
            null
        }
    }

    /** Loads a library sprite as a Bitmap without importing it into a project. */
    fun loadBitmap(context: Context, item: Item): Bitmap? = try {
        context.assets.open("$ROOT/${item.relativePath}").use { BitmapFactory.decodeStream(it) }
    } catch (e: Exception) {
        Logger.e("Asset library decode failed for ${item.relativePath}", e)
        null
    }

    /** Copies every item, used when a template wants the full starter kit. */
    fun installAll(context: Context, projectRoot: File): List<String> =
        items.mapNotNull { install(context, projectRoot, it) }
}
