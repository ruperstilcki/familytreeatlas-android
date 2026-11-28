package app.familytreeatlas.core.gedcom

/** Encodings found in GEDCOM files (SPEC §8.1). */
enum class GedcomCharset {
    UTF8, UTF16LE, UTF16BE, ANSEL, ASCII, CP1250, CP1251, CP1252, CP437, MAC_ROMAN;

    /** Decodes [bytes] (without any byte order mark). */
    fun decode(bytes: ByteArray): String = when (this) {
        UTF8 -> bytes.decodeToString()
        UTF16LE -> utf16(bytes, littleEndian = true)
        UTF16BE -> utf16(bytes, littleEndian = false)
        ANSEL -> Ansel.decode(bytes)
        ASCII, CP1252 -> singleByte(bytes, CharTables.CP1252)
        CP1250 -> singleByte(bytes, CharTables.CP1250)
        CP1251 -> singleByte(bytes, CharTables.CP1251)
        CP437 -> singleByte(bytes, CharTables.CP437)
        MAC_ROMAN -> singleByte(bytes, CharTables.MAC_ROMAN)
    }
}

/**
 * The encoding of a GEDCOM file. [charset] is `null` when it cannot be trusted (no `CHAR`, or
 * `CHAR` says ASCII/ANSI but the file has other bytes, or `CHAR UTF-8` but the bytes are not
 * UTF-8): then the user chooses Windows-1250 (Latin) or Windows-1251 (Cyrillic).
 */
data class GedcomEncoding(val charset: GedcomCharset?, val declared: String?, val bomLength: Int = 0)

object GedcomCharsets {
    /** Looks at the byte order mark, the byte pattern and the `HEAD.CHAR` line. */
    fun detect(bytes: ByteArray): GedcomEncoding {
        fun at(i: Int) = if (i < bytes.size) bytes[i].toInt() and 0xFF else -1
        if (at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF) return GedcomEncoding(GedcomCharset.UTF8, null, 3)
        if (at(0) == 0xFF && at(1) == 0xFE) return GedcomEncoding(GedcomCharset.UTF16LE, null, 2)
        if (at(0) == 0xFE && at(1) == 0xFF) return GedcomEncoding(GedcomCharset.UTF16BE, null, 2)
        // "0 HEAD" in UTF-16 without a byte order mark.
        if (at(0) == '0'.code && at(1) == 0) return GedcomEncoding(GedcomCharset.UTF16LE, null)
        if (at(0) == 0 && at(1) == '0'.code) return GedcomEncoding(GedcomCharset.UTF16BE, null)

        val declared = declaredCharset(bytes)
        val highBytes = bytes.any { it < 0 }
        val validUtf8 = runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.isSuccess
        val isGedcom7 = gedcomVersion(bytes)?.startsWith("7") == true

        val charset = when (declared?.uppercase()?.replace("-", "")?.replace(" ", "")) {
            "UTF8", "UNICODE" -> if (validUtf8) GedcomCharset.UTF8 else null
            "ANSEL" -> GedcomCharset.ANSEL
            "ASCII", "ANSI", "IBMWINDOWS", "WINDOWS" -> when {
                !highBytes -> GedcomCharset.ASCII
                else -> null // "ANSI" in Serbian files is usually 1250 or 1251: ask
            }
            "WINDOWS1250", "CP1250", "CODEPAGE1250" -> GedcomCharset.CP1250
            "WINDOWS1251", "CP1251", "CODEPAGE1251" -> GedcomCharset.CP1251
            "WINDOWS1252", "CP1252", "ISO88591", "LATIN1" -> GedcomCharset.CP1252
            "IBMPC", "IBMDOS", "CP437" -> GedcomCharset.CP437
            "MACINTOSH", "MACROMAN" -> GedcomCharset.MAC_ROMAN
            null -> when {
                isGedcom7 && validUtf8 -> GedcomCharset.UTF8 // GEDCOM 7 is always UTF-8
                !highBytes -> GedcomCharset.ASCII
                else -> null
            }
            else -> if (!highBytes) GedcomCharset.ASCII else null
        }
        return GedcomEncoding(charset, declared)
    }

    /** Decodes with [charset] (or the detected one), skipping a byte order mark. */
    fun decode(bytes: ByteArray, charset: GedcomCharset): String {
        val bom = detect(bytes).bomLength
        return charset.decode(if (bom > 0) bytes.copyOfRange(bom, bytes.size) else bytes)
    }

    /** Reads the `CHAR` value from the header (ASCII-compatible encodings only). */
    private fun declaredCharset(bytes: ByteArray): String? = headerValue(bytes, "CHAR")

    private fun gedcomVersion(bytes: ByteArray): String? = headerValue(bytes, "VERS")

    private fun headerValue(bytes: ByteArray, tag: String): String? {
        val head = bytes.copyOfRange(0, minOf(bytes.size, 4096)).map { b -> (b.toInt() and 0xFF).let { if (it < 0x80) it.toChar() else '?' } }.joinToString("")
        for (raw in head.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("0 ") && !line.startsWith("0 HEAD")) break
            val parts = line.split(Regex("\\s+"), limit = 3)
            if (parts.size == 3 && parts[1] == tag) return parts[2].trim()
        }
        return null
    }
}

private fun singleByte(bytes: ByteArray, high: String): String {
    val out = CharArray(bytes.size)
    for (i in bytes.indices) {
        val b = bytes[i].toInt() and 0xFF
        out[i] = if (b < 0x80) b.toChar() else high[b - 0x80]
    }
    return out.concatToString()
}

private fun utf16(bytes: ByteArray, littleEndian: Boolean): String {
    val out = StringBuilder(bytes.size / 2)
    var i = 0
    while (i + 1 < bytes.size) {
        val lo = bytes[i].toInt() and 0xFF
        val hi = bytes[i + 1].toInt() and 0xFF
        out.append((if (littleEndian) (hi shl 8) or lo else (lo shl 8) or hi).toChar())
        i += 2
    }
    return out.toString()
}

/**
 * ANSEL (ANSI Z39.47), the GEDCOM 5.5 default. Diacritics are separate bytes placed *before* the
 * letter; they are moved after it and composed into one letter where Unicode has one.
 */
internal object Ansel {
    private val SPACING: Map<Int, Char> = mapOf(
        0xA1 to 'Ł', 0xA2 to 'Ø', 0xA3 to 'Đ', 0xA4 to 'Þ', 0xA5 to 'Æ', 0xA6 to 'Œ', 0xA7 to 'ʹ', 0xA8 to '·',
        0xA9 to '♭', 0xAA to '®', 0xAB to '±', 0xAC to 'Ơ', 0xAD to 'Ư', 0xAE to 'ʼ', 0xB0 to 'ʻ', 0xB1 to 'ł',
        0xB2 to 'ø', 0xB3 to 'đ', 0xB4 to 'þ', 0xB5 to 'æ', 0xB6 to 'œ', 0xB7 to 'ʺ', 0xB8 to 'ı', 0xB9 to '£',
        0xBA to 'ð', 0xBC to 'ơ', 0xBD to 'ư', 0xBE to '□', 0xBF to '■', 0xC0 to '°', 0xC1 to 'ℓ', 0xC2 to '℗',
        0xC3 to '©', 0xC4 to '♯', 0xC5 to '¿', 0xC6 to '¡', 0xC7 to 'ß', 0xC8 to '€', 0xCD to 'e', 0xCE to 'o',
        0xCF to 'ß',
    )
    private val COMBINING: Map<Int, Char> = mapOf(
        0xE0 to '̉', 0xE1 to '̀', 0xE2 to '́', 0xE3 to '̂', 0xE4 to '̃', 0xE5 to '̄',
        0xE6 to '̆', 0xE7 to '̇', 0xE8 to '̈', 0xE9 to '̌', 0xEA to '̊', 0xEB to '︠',
        0xEC to '︡', 0xED to '̕', 0xEE to '̋', 0xEF to '̐', 0xF0 to '̧', 0xF1 to '̨',
        0xF2 to '̣', 0xF3 to '̤', 0xF4 to '̥', 0xF5 to '̳', 0xF6 to '̲', 0xF7 to '̦',
        0xF8 to '̜', 0xF9 to '̮', 0xFA to '︢', 0xFB to '︣', 0xFE to '̓',
    )
    private val COMPOSED: Map<String, Char> = buildMap {
        val t = CharTables.COMPOSE
        var i = 0
        while (i + 2 < t.length) { put(t.substring(i, i + 2), t[i + 2]); i += 3 }
    }

    fun decode(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size)
        val marks = StringBuilder()
        for (byte in bytes) {
            val b = byte.toInt() and 0xFF
            val mark = COMBINING[b]
            if (mark != null) { marks.append(mark); continue }
            val c = when {
                b < 0x80 -> b.toChar()
                else -> SPACING[b] ?: '�'
            }
            out.append(compose(c, marks))
            marks.clear()
        }
        out.append(marks)
        return out.toString()
    }

    private fun compose(base: Char, marks: CharSequence): String {
        if (marks.isEmpty()) return base.toString()
        var result = base.toString()
        for (m in marks) {
            val composed = if (result.length == 1) COMPOSED["${result[0]}$m"] else null
            result = composed?.toString() ?: (result + m)
        }
        return result
    }
}
