package org.json

/**
 * Minimal stand-in for Android's org.json.JSONArray (headless bench only).
 */
class JSONArray : Iterable<Any?> {
    private val list = ArrayList<Any?>()

    constructor()
    constructor(values: Collection<Any?>) { list.addAll(values) }
    constructor(vararg values: Any?) { values.forEach { put(it) } }

    fun put(value: Boolean): JSONArray { list.add(value); return this }
    fun put(value: Int): JSONArray { list.add(value); return this }
    fun put(value: Long): JSONArray { list.add(value); return this }
    fun put(value: Double): JSONArray {
        if (!value.isFinite()) throw JSONException("Forbidden numeric value: $value")
        list.add(value); return this
    }
    // No put(Float) overload on purpose: JSONArray appends, so a Float would bind
    // to put(Any) and then fail the same way it does on device.
    fun put(value: String?): JSONArray { list.add(value); return this }
    fun put(value: JSONObject?): JSONArray { list.add(value); return this }
    fun put(value: JSONArray?): JSONArray { list.add(value); return this }
    fun put(value: Any?): JSONArray { list.add(value); return this }

    fun length(): Int = list.size
    fun opt(index: Int): Any? = if (index in list.indices) list[index] else null
    fun get(index: Int): Any? = opt(index)
    fun isNull(index: Int): Boolean = opt(index) == null
    fun remove(index: Int) { if (index in list.indices) list.removeAt(index) }
    fun toList(): List<Any?> = ArrayList(list)
    override fun iterator(): Iterator<Any?> = list.iterator()

    fun optString(index: Int, fallback: String = ""): String = opt(index)?.toString() ?: fallback
    fun getString(index: Int): String = optString(index)

    fun optInt(index: Int, fallback: Int = 0): Int = when (val v = opt(index)) {
        is Number -> v.toInt()
        is String -> v.trim().toIntOrNull() ?: fallback
        else -> fallback
    }
    fun getInt(index: Int): Int = optInt(index)

    fun optLong(index: Int, fallback: Long = 0L): Long = when (val v = opt(index)) {
        is Number -> v.toLong()
        is String -> v.trim().toLongOrNull() ?: fallback
        else -> fallback
    }
    fun getLong(index: Int): Long = optLong(index)

    fun optDouble(index: Int, fallback: Double = 0.0): Double = when (val v = opt(index)) {
        is Number -> v.toDouble()
        is String -> v.trim().toDoubleOrNull() ?: fallback
        else -> fallback
    }
    fun getDouble(index: Int): Double = optDouble(index)

    fun optBoolean(index: Int, fallback: Boolean = false): Boolean = when (val v = opt(index)) {
        is Boolean -> v
        is String -> v.toBooleanStrictOrNull() ?: fallback
        else -> fallback
    }
    fun getBoolean(index: Int): Boolean = optBoolean(index)

    fun optJSONObject(index: Int): JSONObject? = opt(index) as? JSONObject
    fun getJSONObject(index: Int): JSONObject = optJSONObject(index) ?: JSONObject()
    fun optJSONArray(index: Int): JSONArray? = opt(index) as? JSONArray
    fun getJSONArray(index: Int): JSONArray = optJSONArray(index) ?: JSONArray()

    fun toString(indentSpaces: Int): String = JsonEngine.write(this, indentSpaces, 0)
    override fun toString(): String = JsonEngine.write(this, 0, 0)
}
