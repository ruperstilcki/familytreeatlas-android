package app.familytreeatlas.core.geo

import kotlin.math.abs
import kotlin.math.roundToLong

/** A point on the map in degrees (WGS 84, as GPS and Google Maps use). */
data class LatLng(val lat: Double, val lng: Double)

/**
 * Reads coordinates as people copy them from a map (SPEC §5.2, grave location):
 *
 * - decimal degrees, latitude first: `44.8125, 20.4612` (as Google Maps shows a dropped pin);
 * - with N/S/E/W before or after the number: `44.8125° N, 20.4612° E`, `N44.8125 E20.4612`;
 * - degrees, minutes and seconds: `44°48'45.0"N 20°27'40.3"E`;
 * - a Google Maps or `geo:` link that holds them (`…!3d44.8125!4d20.4612`, `?q=44.8125,20.4612`,
 *   `/@44.8125,20.4612,17z`). Short links (`maps.app.goo.gl`) hold none.
 *
 * Values are rounded to six decimals (about 10 cm). `null` when there are no coordinates or they
 * are out of range.
 */
fun parseCoordinates(text: String): LatLng? {
    val s = text.trim()
    if (s.isEmpty()) return null
    if (s.contains("://") || s.startsWith("geo:", ignoreCase = true)) return fromLink(s)
    return fromText(s)
}

/** `44.8125, 20.4612`: decimal degrees with at most six decimals, read back by [parseCoordinates]. */
fun formatCoordinates(p: LatLng): String = "${decimal(p.lat)}, ${decimal(p.lng)}"

private const val NUMBER = """[-+]?\d+(?:\.\d+)?"""

/** In order of preference: the pin itself, a query, a `geo:` point, the middle of the view. */
private val LINK_PATTERNS = listOf(
    Regex("""!3d($NUMBER)!4d($NUMBER)"""),
    Regex("""[?&](?:q|query|ll|sll|destination|daddr|center)=(?:loc:)?($NUMBER)\s*,\s*($NUMBER)"""),
    Regex("""^geo:($NUMBER),($NUMBER)""", RegexOption.IGNORE_CASE),
    Regex("""@($NUMBER),($NUMBER)"""),
)

private fun fromLink(link: String): LatLng? {
    val s = link.replace("%2C", ",", ignoreCase = true).replace("%20", " ").replace('+', ' ')
    for (pattern in LINK_PATTERNS) {
        val m = pattern.find(s) ?: continue
        val p = point(m.groupValues[1].toDouble(), m.groupValues[2].toDouble())
        // geo:0,0?q=… means "no point here, search for q"; a later pattern may still find one.
        if (p != null && !(p.lat == 0.0 && p.lng == 0.0)) return p
    }
    return null
}

/** One coordinate: a number, optionally with minutes and seconds after a degree sign. */
private const val DEGREES = """($NUMBER)\s*(?:°\s*(?:(\d+(?:\.\d+)?)\s*'\s*)?(?:(\d+(?:\.\d+)?)\s*"\s*)?)?"""
private val PREFIXED = Regex("""([NSEW])\s*$DEGREES""")
private val SUFFIXED = Regex("""$DEGREES\s*([NSEW])?""")
private val SEPARATORS = Regex("""[\s,;/]*""")

private class Part(val value: Double, val hemisphere: Char?)

private fun fromText(text: String): LatLng? {
    val s = text.uppercase()
        .replace('º', '°').replace('˚', '°')
        .replace('′', '\'').replace('’', '\'').replace('‘', '\'')
        .replace('″', '"').replace('”', '"').replace('“', '"').replace("''", "\"")
    // Letters before the numbers ("N44 E20") or after them ("44N 20E"), not mixed.
    val prefixed = s.first() in "NSEW"
    val matches = (if (prefixed) PREFIXED else SUFFIXED).findAll(s).filter { it.value.isNotBlank() }.toList()
    if (matches.size != 2) return null
    // Nothing else may be in the text: "Novo groblje 12" is not a coordinate.
    var rest = s
    matches.asReversed().forEach { rest = rest.removeRange(it.range) }
    if (!SEPARATORS.matches(rest)) return null

    val parts = matches.map { m ->
        val g = m.groupValues
        val (hemisphere, number, minutes, seconds) =
            if (prefixed) listOf(g[1], g[2], g[3], g[4]) else listOf(g[4], g[1], g[2], g[3])
        val degrees = number.toDouble()
        val min = minutes.toDoubleOrNull() ?: 0.0
        val sec = seconds.toDoubleOrNull() ?: 0.0
        if (min >= 60 || sec >= 60) return null
        val value = abs(degrees) + min / 60 + sec / 3600
        val h = hemisphere.firstOrNull()
        val negative = h == 'S' || h == 'W' || (h == null && number.startsWith("-"))
        Part(if (negative) -value else value, h)
    }
    val (a, b) = parts
    val aLat = a.hemisphere?.let { it == 'N' || it == 'S' }
    val bLat = b.hemisphere?.let { it == 'N' || it == 'S' }
    return when {
        aLat != null && aLat == bLat -> null
        aLat == false || bLat == true -> point(b.value, a.value)
        else -> point(a.value, b.value)
    }
}

private fun point(lat: Double, lng: Double): LatLng? {
    if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
    return LatLng(round6(lat), round6(lng))
}

private fun round6(v: Double): Double = (v * 1_000_000).roundToLong() / 1_000_000.0

private fun decimal(v: Double): String {
    val micro = (v * 1_000_000).roundToLong()
    val sign = if (micro < 0) "-" else ""
    val a = abs(micro)
    val fraction = (a % 1_000_000).toString().padStart(6, '0').trimEnd('0')
    return sign + (a / 1_000_000) + if (fraction.isEmpty()) "" else ".$fraction"
}
