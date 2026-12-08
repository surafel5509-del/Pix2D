package org.json

/**
 * Tiny JSON serializer/parser for the headless bench (tools/headless only).
 * Mirrors Android's org.json shapes: objects, arrays, strings, numbers,
 * booleans and null. Values are stored as Kotlin types.
 */
internal object JsonEngine {

    fun write(value: Any?, indent: Int, depth: Int): String = when (value) {
        null -> "null"
        is JSONObject -> writeObject(value, indent, depth)
        is JSONArray -> writeArray(value, indent, depth)
        is String -> quote(value)
        is Boolean -> value.toString()
        is Double -> trimDouble(value)
        is Float -> trimDouble(value.toDouble())
        else -> value.toString()
    }

    private fun trimDouble(d: Double): String =
        if (d == Math.rint(d) && !d.isInfinite() && kotlin.math.abs(d) < 1e15) d.toLong().toString()
        else d.toString()

    private fun writeObject(o: JSONObject, indent: Int, depth: Int): String {
        if (o.lengthValue() == 0) return "{}"
        val sb = StringBuilder("{")
        var first = true
        for (key in o.keys()) {
            if (!first) sb.append(',')
            first = false
            newline(sb, indent, depth + 1)
            sb.append(quote(key)).append(if (indent > 0) ": " else ":")
            sb.append(write(o.optValue(key), indent, depth + 1))
        }
        newline(sb, indent, depth)
        return sb.append('}').toString()
    }

    private fun writeArray(a: JSONArray, indent: Int, depth: Int): String {
        if (a.length() == 0) return "[]"
        val sb = StringBuilder("[")
        for (i in 0 until a.length()) {
            if (i > 0) sb.append(',')
            newline(sb, indent, depth + 1)
            sb.append(write(a.opt(i), indent, depth + 1))
        }
        newline(sb, indent, depth)
        return sb.append(']').toString()
    }

    private fun newline(sb: StringBuilder, indent: Int, depth: Int) {
        if (indent <= 0) return
        sb.append('\n')
        repeat(indent * depth) { sb.append(' ') }
    }

    fun quote(value: String): String {
        val sb = StringBuilder("\"")
        for (c in value) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (c.code < 0x20) sb.append("\\u%04x".format(c.code)) else sb.append(c)
            }
        }
        return sb.append('"').toString()
    }

    fun parseObject(text: String): JSONObject {
        val parsed = Parser(text).parseValue()
        return parsed as? JSONObject ?: throw IllegalStateException("Not a JSON object: $text")
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skip()
            if (pos >= src.length) throw IllegalStateException("Unexpected end of JSON")
            return when (val c = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                else -> parseNumber()
            }
        }

        private fun expect(literal: String) {
            require(src.startsWith(literal, pos)) { "Expected $literal at $pos" }
            pos += literal.length
        }

        private fun parseObject(): JSONObject {
            val o = JSONObject()
            pos++
            skip()
            if (pos < src.length && src[pos] == '}') { pos++; return o }
            while (true) {
                skip()
                val key = parseString()
                skip()
                require(src[pos] == ':') { "Expected ':' at $pos" }
                pos++
                o.put(key, parseValue())
                skip()
                when (val c = src[pos++]) {
                    '}' -> return o
                    ',' -> Unit
                    else -> throw IllegalStateException("Expected ',' or '}' at ${pos - 1}, saw $c")
                }
            }
        }

        private fun parseArray(): JSONArray {
            val a = JSONArray()
            pos++
            skip()
            if (pos < src.length && src[pos] == ']') { pos++; return a }
            while (true) {
                a.put(parseValue())
                skip()
                when (val c = src[pos++]) {
                    ']' -> return a
                    ',' -> Unit
                    else -> throw IllegalStateException("Expected ',' or ']' at ${pos - 1}, saw $c")
                }
            }
        }

        private fun parseString(): String {
            val sb = StringBuilder()
            require(src[pos] == '"') { "Expected string at $pos" }
            pos++
            while (true) {
                val c = src[pos++]
                if (c == '"') break
                if (c == '\\') {
                    when (val esc = src[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> { sb.append(src.substring(pos, pos + 4).toInt(16).toChar()); pos += 4 }
                        else -> sb.append(esc)
                    }
                } else sb.append(c)
            }
            return sb.toString()
        }

        private fun parseNumber(): Any {
            val start = pos
            while (pos < src.length && "+-0123456789.eE".contains(src[pos])) pos++
            val raw = src.substring(start, pos)
            return if (raw.contains('.') || raw.contains('e') || raw.contains('E')) raw.toDouble()
            else {
                val l = raw.toLong()
                if (l >= Int.MIN_VALUE && l <= Int.MAX_VALUE) l.toInt() else l
            }
        }

        private fun skip() { while (pos < src.length && src[pos].isWhitespace()) pos++ }
    }
}
