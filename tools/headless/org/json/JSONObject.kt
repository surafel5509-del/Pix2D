package org.json

/**
 * Minimal stand-in for Android's org.json.JSONObject, used only by the headless
 * test bench (tools/headless). Mirrors the API subset the Pix2D engine uses so
 * scene serialization can be executed on a plain JVM.
 */
class JSONObject private constructor(private val map: LinkedHashMap<String, Any?>) {

    constructor() : this(LinkedHashMap())

    // Same constructor forms the Android framework class offers, so bench code
    // and engine code can be written against one API.
    constructor(source: String) : this(LinkedHashMap(JsonEngine.parseObject(source).map))

    fun put(key: String, value: Boolean): JSONObject { map[key] = value; return this }
    fun put(key: String, value: Int): JSONObject { map[key] = value; return this }
    fun put(key: String, value: Long): JSONObject { map[key] = value; return this }
    fun put(key: String, value: Double): JSONObject {
        // Android's org.json rejects NaN and infinities here. The bench stub used to
        // accept them, which hid a real device failure where a scene silently failed
        // to save because one float was not finite.
        checkFinite(key, value)
        map[key] = value
        return this
    }
    // Deliberately NOT an overload: Android's org.json.JSONObject has no
    // put(String, float). Omitting it here makes a Float argument bind to
    // put(String, Any) — which compiles and then throws, exactly like the device
    // does — so the bench reproduces that bug class instead of hiding it.
    fun putFloatForTestsOnly(key: String, value: Float): JSONObject = put(key, value.toDouble())
    fun put(key: String, value: String?): JSONObject { map[key] = value; return this }
    fun put(key: String, value: JSONObject?): JSONObject { map[key] = value; return this }
    fun put(key: String, value: JSONArray?): JSONObject { map[key] = value; return this }
    fun put(key: String, value: Any?): JSONObject {
        // Android's org.json has no put(String, float) overload, so a Float argument
        // lands here — and on device it becomes a NoSuchMethodError at runtime. Fail
        // the same way here so the bench catches it instead of hiding it.
        if (value is Float) {
            throw NoSuchMethodError("org.json.JSONObject.put(java.lang.String, float)")
        }
        if (value is Double) checkFinite(key, value)
        map[key] = value
        return this
    }

    private fun checkFinite(key: String, value: Double) {
        if (!value.isFinite()) throw org.json.JSONException("Forbidden numeric value: $value (key \"$key\")")
    }
    fun putOpt(key: String?, value: Any?): JSONObject {
        if (key != null && value != null) map[key] = value
        return this
    }

    fun has(key: String): Boolean = map.containsKey(key)
    fun isNull(key: String): Boolean = map[key] == null
    fun opt(key: String): Any? = map[key]
    fun get(key: String): Any? = map[key]
    fun remove(key: String): Any? = map.remove(key)
    fun keys(): Set<String> = map.keys
    fun length(): Int = map.size
    fun lengthValue(): Int = map.size
    fun optValue(key: String): Any? = map[key]

    fun optString(key: String, fallback: String = ""): String {
        val v = map[key] ?: return fallback
        return v.toString()
    }
    fun getString(key: String): String = optString(key)

    fun optInt(key: String, fallback: Int = 0): Int = when (val v = map[key]) {
        is Number -> v.toInt()
        is String -> v.trim().toIntOrNull() ?: fallback
        else -> fallback
    }
    fun getInt(key: String): Int = optInt(key)

    fun optLong(key: String, fallback: Long = 0L): Long = when (val v = map[key]) {
        is Number -> v.toLong()
        is String -> v.trim().toLongOrNull() ?: fallback
        else -> fallback
    }
    fun getLong(key: String): Long = optLong(key)

    fun optDouble(key: String, fallback: Double = 0.0): Double = when (val v = map[key]) {
        is Number -> v.toDouble()
        is String -> v.trim().toDoubleOrNull() ?: fallback
        else -> fallback
    }
    fun getDouble(key: String): Double = optDouble(key)

    fun optBoolean(key: String, fallback: Boolean = false): Boolean = when (val v = map[key]) {
        is Boolean -> v
        is String -> v.toBooleanStrictOrNull() ?: fallback
        else -> fallback
    }
    fun getBoolean(key: String): Boolean = optBoolean(key)

    fun optJSONObject(key: String): JSONObject? = map[key] as? JSONObject
    fun getJSONObject(key: String): JSONObject = optJSONObject(key) ?: JSONObject()
    fun optJSONArray(key: String): JSONArray? = map[key] as? JSONArray
    fun getJSONArray(key: String): JSONArray = optJSONArray(key) ?: JSONArray()

    fun names(): JSONArray {
        val array = JSONArray()
        map.keys.forEach { array.put(it) }
        return array
    }

    fun toString(indentSpaces: Int): String = JsonEngine.write(this, indentSpaces, 0)
    override fun toString(): String = JsonEngine.write(this, 0, 0)

    companion object {
        fun fromString(text: String): JSONObject = JsonEngine.parseObject(text)
        fun quote(data: String): String = JsonEngine.quote(data)
    }
}
