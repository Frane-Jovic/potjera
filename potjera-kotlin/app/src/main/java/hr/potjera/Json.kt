package hr.potjera

/**
 * Mini JSON parser + escaping u Kotlinu (bez vanjskih biblioteka).
 * @JvmStatic metode koristi i Java engine ekipne igre (PotjeraIgra / PotjeraServer).
 */
object Json {
    @JvmStatic
    fun parse(s: String?): Any? = if (s == null) null else Parser(s).vrijednost()

    @JvmStatic
    @Suppress("UNCHECKED_CAST")
    fun obj(o: Any?): Map<String, Any?>? = o as? Map<String, Any?>

    @JvmStatic
    @Suppress("UNCHECKED_CAST")
    fun list(o: Any?): List<Any?>? = o as? List<Any?>

    @JvmStatic
    fun str(m: Map<String, Any?>?, k: String, def: String): String = (m?.get(k) as? String) ?: def

    @JvmStatic
    fun num(m: Map<String, Any?>?, k: String, def: Int): Int {
        val v = m?.get(k)
        if (v is Number) return v.toInt()
        if (v is String) return v.trim().toIntOrNull() ?: def
        return def
    }

    @JvmStatic
    fun bool(m: Map<String, Any?>?, k: String): Boolean {
        val v = m?.get(k)
        return when (v) {
            is Boolean -> v
            is Number -> v.toInt() != 0
            is String -> v.isNotEmpty()
            else -> false
        }
    }

    @JvmStatic
    fun esc(v: String?): String {
        if (v == null) return "null"
        val b = StringBuilder(v.length + 8)
        b.append('"')
        for (c in v) {
            when (c) {
                '"' -> b.append("\\\"")
                '\\' -> b.append("\\\\")
                '\n' -> b.append("\\n")
                '\r' -> b.append("\\r")
                '\t' -> b.append("\\t")
                else -> if (c.code < 0x20) b.append(String.format("\\u%04x", c.code)) else b.append(c)
            }
        }
        b.append('"')
        return b.toString()
    }

    private class Parser(private val s: String) {
        private var i = 0

        private fun ws() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun vrijednost(): Any? {
            ws()
            if (i >= s.length) return null
            return when (s[i]) {
                '{' -> objekt()
                '[' -> polje()
                '"' -> string()
                else -> {
                    if (s.startsWith("true", i)) { i += 4; true }
                    else if (s.startsWith("false", i)) { i += 5; false }
                    else if (s.startsWith("null", i)) { i += 4; null }
                    else broj()
                }
            }
        }

        private fun objekt(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            i++ // {
            ws()
            if (i < s.length && s[i] == '}') { i++; return m }
            while (i < s.length) {
                ws()
                if (i >= s.length || s[i] != '"') break
                val k = string()
                ws()
                if (i < s.length && s[i] == ':') i++
                m[k] = vrijednost()
                ws()
                if (i < s.length && s[i] == ',') { i++; continue }
                if (i < s.length && s[i] == '}') i++
                break
            }
            return m
        }

        private fun polje(): List<Any?> {
            val l = ArrayList<Any?>()
            i++ // [
            ws()
            if (i < s.length && s[i] == ']') { i++; return l }
            while (i < s.length) {
                l.add(vrijednost())
                ws()
                if (i < s.length && s[i] == ',') { i++; continue }
                if (i < s.length && s[i] == ']') i++
                break
            }
            return l
        }

        private fun string(): String {
            val b = StringBuilder()
            i++ // "
            while (i < s.length) {
                val c = s[i++]
                if (c == '"') break
                if (c == '\\' && i < s.length) {
                    when (val e = s[i++]) {
                        'n' -> b.append('\n')
                        't' -> b.append('\t')
                        'r' -> b.append('\r')
                        'b' -> b.append('\b')
                        'f' -> b.append('\u000C')
                        'u' -> {
                            if (i + 4 <= s.length) {
                                val hex = s.substring(i, i + 4).toIntOrNull(16)
                                if (hex != null) b.append(hex.toChar())
                                i += 4
                            }
                        }
                        else -> b.append(e)
                    }
                } else b.append(c)
            }
            return b.toString()
        }

        private fun broj(): Any? {
            val st = i
            while (i < s.length && "+-0123456789.eE".indexOf(s[i]) >= 0) i++
            return s.substring(st, i).toDoubleOrNull()
        }
    }
}
