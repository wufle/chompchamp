package au.chompchamp

import java.net.URLDecoder
import java.util.Locale

/**
 * A mark sent to someone else in a message: a link to the planner's website that also opens in this app. The mark is
 * all in the part after "#", which browsers never send to the server. Mirrors sharedMark* in the planner's core.js.
 */
data class SharedMark(val lat: Double, val lon: Double, val name: String, val depth: String? = null) {
    val pos get() = LatLon(lat, lon)

    /** The mark first, so a link cut short in a message still has the position. */
    fun link() = "$SITE#mark=" + String.format(Locale.US, "%.6f,%.6f", lat, lon) + "&name=${code(cleanName(name))}" +
        (cleanDepth(depth)?.let { "&depth=${code(it)}" } ?: "")

    /** The whole message, readable without the link. */
    fun message() = listOfNotNull(
        cleanName(name),
        "${Geo.formatDdm(lat, true)} ${Geo.formatDdm(lon, false)}",
        cleanDepth(depth)?.let { "Depth (est.): ${Geo.depthText(it)}" },
        link(),
    ).joinToString("\n")

    /** The same mark, when it's opened again or by whoever sent it. Links keep six decimals. */
    fun isSameAs(m: Mark) = Math.abs(m.lat - lat) < 2e-6 && Math.abs(m.lon - lon) < 2e-6 && cleanName(m.name) == name

    companion object {
        const val SITE = "https://wufle.github.io/chompchamp/"
        const val SCHEME = "chompchamp"

        private val LINK = Regex("[#?]mark=(-?\\d{1,2}(?:\\.\\d{1,12})?)(?:,|%2C)(-?\\d{1,3}(?:\\.\\d{1,12})?)((?:&[a-z]+=[^&\\s#]*)*)",
            RegexOption.IGNORE_CASE)
        private val DEPTH = Regex(">?\\d{1,5}(?:\\.\\d{1,3})?(?:–\\d{1,5}(?:\\.\\d{1,3})?)?")

        /** From a link, or a message with one in it. Null if there's none. Anyone can write one, so everything is checked. */
        fun parse(text: String): SharedMark? {
            val (la, lo, rest) = LINK.find(text)?.destructured ?: return null
            val lat = la.toDouble()
            val lon = lo.toDouble()
            if (Math.abs(lat) > 90 || Math.abs(lon) > 180) return null
            fun part(key: String) = rest.split('&').firstOrNull { it.startsWith("$key=") }?.substringAfter('=')
                ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            return SharedMark(lat, lon, cleanName(part("name").orEmpty()), cleanDepth(part("depth")))
        }

        private fun cleanName(s: String) = s.replace(Regex("[\\u0000-\\u001f\\u007f\\s]+"), " ").trim().take(60).trim().ifEmpty { "Shared mark" }
        private fun cleanDepth(s: String?) = s?.trim()?.takeIf { DEPTH.matches(it) }

        /** Percent-encodes all but letters, digits, "-" and "_": message apps end a link at things like ")" or a last ".". */
        private fun code(s: String) = s.toByteArray(Charsets.UTF_8).joinToString("") { b ->
            val c = b.toInt() and 0xff
            if (c < 128 && (c.toChar().isLetterOrDigit() || c == '-'.code || c == '_'.code)) c.toChar().toString()
            else String.format(Locale.US, "%%%02X", c)
        }
    }
}
