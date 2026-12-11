package com.example.carwithin

import android.content.Context
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import org.json.JSONObject

/**
 * Display-time Thai translation.
 *
 * The app's logic builds, stores and compares its original Chinese strings, so this layer leaves
 * them untouched and translates only when text is shown. `assets/i18n/th.json` maps each Chinese
 * fragment from the source (string literals, and the literal parts of string templates) to Thai.
 * A shown string is translated by exact match first, then by format patterns (`%d`, `%.1f`…), then
 * by replacing the longest known fragment at each position, which covers messages assembled from
 * fragments and runtime values. Unknown text is shown unchanged.
 */
object ThaiText {
    private const val PREFS = "app_language"
    private const val KEY_THAI = "thai"
    private val PUNCTUATION = mapOf(
        '（' to " (", '）' to ")", '，' to ", ", '：' to ": ", '；' to "; ", '。' to " ", '、' to ", ",
        '“' to "\"", '”' to "\"", '「' to "\"", '」' to "\"", '！' to "!", '？' to "?",
    )
    private val FORMAT = Regex("""%(?:\d+\$)?[-+#0,(]*\d*(?:\.\d+)?[dfsxX]""")

    @Volatile var enabled: Boolean = true
        private set
    @Volatile private var loaded = false
    private var exact: Map<String, String> = emptyMap()
    private var byFirstChar: Map<Char, List<Pair<String, String>>> = emptyMap()
    private var singles: Map<Char, String> = emptyMap()
    private var formats: List<Pair<Regex, List<String>>> = emptyList()
    private val cache = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 1024
    }

    fun init(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val app = context.applicationContext
            enabled = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_THAI, true)
            runCatching {
                val json = JSONObject(app.assets.open("i18n/th.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
                val whole = HashMap<String, String>()
                val fragments = ArrayList<Pair<String, String>>()
                val words = HashMap<Char, String>()
                val patterns = ArrayList<Pair<Regex, List<String>>>()
                for (key in json.keys()) {
                    val value = json.getString(key)
                    whole[key] = value
                    if (FORMAT.containsMatchIn(key)) formatRule(key, value)?.let { patterns += it }
                    else if (key.length > 1) fragments += key to value
                    // One-character words such as 开 / 关 only when they stand alone, see lookup.
                    else words[key[0]] = value
                }
                exact = whole
                byFirstChar = fragments.sortedByDescending { it.first.length }.groupBy { it.first[0] }
                formats = patterns
                singles = words
            }
            loaded = true
        }
    }

    fun setEnabled(context: Context, thai: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_THAI, thai).apply()
        enabled = thai
        synchronized(cache) { cache.clear() }
    }

    fun translate(text: String): String {
        if (!enabled || !loaded || text.none(::isCjk)) return text
        synchronized(cache) { cache[text]?.let { return it } }
        val result = lookup(text)
        synchronized(cache) { cache[text] = result }
        return result
    }

    private fun lookup(text: String): String {
        exact[text]?.let { return it }
        val trimmed = text.trim()
        if (trimmed.length != text.length) exact[trimmed]?.let { value ->
            val start = text.indexOf(trimmed)
            return text.substring(0, start) + value + text.substring(start + trimmed.length)
        }
        var source = text
        for ((pattern, parts) in formats) {
            source = pattern.replace(source) { match ->
                buildString {
                    parts.forEachIndexed { index, part ->
                        append(part)
                        if (index < parts.lastIndex) append(match.groupValues.getOrElse(index + 1) { "" })
                    }
                }
            }
        }
        val out = StringBuilder(source.length + 16)
        var i = 0
        while (i < source.length) {
            val hit = byFirstChar[source[i]]?.firstOrNull { source.startsWith(it.first, i) }
            val single = if (hit == null) singles[source[i]] else null
            if (hit != null) {
                out.append(hit.second)
                i += hit.first.length
            } else if (single != null && !isIdeograph(source.getOrNull(i - 1)) && !isIdeograph(source.getOrNull(i + 1))) {
                out.append(single)
                i++
            } else {
                out.append(source[i])
                i++
            }
        }
        return fixPunctuation(out.toString())
    }

    /** Chinese full-width punctuation left between translated parts, in Thai/ASCII form. */
    private fun fixPunctuation(text: String): String {
        if (text.none { it in PUNCTUATION }) return text
        val out = StringBuilder(text.length + 8)
        for (c in text) out.append(PUNCTUATION[c] ?: c.toString())
        return out.toString().replace("( ", "(").replace("  ", " ")
    }

    /** "峰值 %.1f A" → regex `峰值 (number) A`, and the Thai text split at its specifiers. */
    private fun formatRule(key: String, value: String): Pair<Regex, List<String>>? {
        val keySpecs = FORMAT.findAll(key).map { it.value }.toList()
        val valueParts = value.split(FORMAT)
        if (valueParts.size != keySpecs.size + 1) return null
        val pattern = StringBuilder()
        var last = 0
        for (match in FORMAT.findAll(key)) {
            pattern.append(Regex.escape(key.substring(last, match.range.first)))
            pattern.append(if (match.value.endsWith("s")) "(.*?)" else """(-?[0-9A-Fa-f]+(?:[.,]\d+)?)""")
            last = match.range.last + 1
        }
        pattern.append(Regex.escape(key.substring(last)))
        return runCatching { Regex(pattern.toString()) to valueParts }.getOrNull()
    }

    private fun isIdeograph(c: Char?) = c != null && c in '\u4e00'..'\u9fff'

    private fun isCjk(c: Char) = c in '一'..'鿿' || c in '　'..'〿' || c in '＀'..'￯'
}

/** Text shown to the user, translated when the Thai language is on. */
fun uiText(text: String): String = ThaiText.translate(text)

/**
 * Same-package stand-in for Material 3 `Text(String)`: it takes precedence over the
 * `androidx.compose.material3.*` import, so every plain-text label in this package is translated.
 * `Text(AnnotatedString)` calls still resolve to Material 3.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    textAlign: TextAlign? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current,
) {
    androidx.compose.material3.Text(
        uiText(text), modifier, color = color, fontWeight = fontWeight, fontFamily = fontFamily,
        textAlign = textAlign, overflow = overflow, maxLines = maxLines, style = style,
    )
}
