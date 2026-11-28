package app.familytreeatlas.core.text

/**
 * Folds text for search and matching (SPEC §6, §9.2): Cyrillic becomes Latin, diacritics are
 * removed, case is ignored, and anything that is not a letter or digit becomes a single space.
 *
 * Then `đ`, `dj` and `d` are treated alike, so Ђурић = Đurić = Djuric = Duric (all `duric`).
 */
fun normalizeName(text: String): String {
    val folded = foldText(text)
    return folded.replace("dj", "d")
}

/**
 * Like [normalizeName] but keeps `dj` (`đ` becomes `dj`). For parsing words such as month names,
 * where collapsing `dj` would only add ambiguity.
 */
fun foldText(text: String): String {
    val out = StringBuilder(text.length)
    var pendingSpace = false
    for (c in text.lowercase()) {
        val mapped: String = when {
            c in 'a'..'z' || c in '0'..'9' -> c.toString()
            c.code in COMBINING_MARKS -> "" // decomposed diacritic: drop it
            else -> CYRILLIC[c] ?: SPECIAL[c] ?: LATIN_FROM.indexOf(c).let { if (it >= 0) LATIN_TO[it].toString() else null }
                ?: if (c.isLetterOrDigit()) c.toString() else " "
        }
        if (mapped == " ") {
            pendingSpace = out.isNotEmpty()
        } else if (mapped.isNotEmpty()) {
            if (pendingSpace) out.append(' ')
            pendingSpace = false
            out.append(mapped)
        }
    }
    return out.toString()
}

private val COMBINING_MARKS = 0x0300..0x036F

/** Serbian Cyrillic per the official transliteration, plus other common Cyrillic letters. */
private val CYRILLIC: Map<Char, String> = mapOf(
    'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'ђ' to "dj", 'е' to "e", 'ж' to "z",
    'з' to "z", 'и' to "i", 'ј' to "j", 'к' to "k", 'л' to "l", 'љ' to "lj", 'м' to "m", 'н' to "n",
    'њ' to "nj", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'ћ' to "c", 'у' to "u",
    'ф' to "f", 'х' to "h", 'ц' to "c", 'ч' to "c", 'џ' to "dz", 'ш' to "s",
    // Russian, Ukrainian, Bulgarian, Macedonian
    'й' to "j", 'ы' to "y", 'э' to "e", 'ю' to "ju", 'я' to "ja", 'ё' to "e", 'щ' to "sc",
    'ъ' to "", 'ь' to "", 'і' to "i", 'ї' to "ji", 'є' to "je", 'ґ' to "g", 'ѓ' to "g", 'ќ' to "k", 'ѕ' to "dz",
)

/** Latin letters that do not decompose into a base letter and a mark. */
private val SPECIAL: Map<Char, String> = mapOf(
    'đ' to "dj", 'ß' to "ss", 'æ' to "ae", 'œ' to "oe", 'ø' to "o", 'ł' to "l", 'þ' to "th", 'ð' to "d",
    'ı' to "i", 'ħ' to "h", 'ŋ' to "n", 'ŧ' to "t",
)

// Generated with Python unicodedata: lowercase letters in U+00C0..U+024F and U+1E00..U+1EFF
// whose NFD is an ASCII letter followed only by combining marks.
private const val LATIN_FROM =
    "àáâãäåçèéêëìíîïñòóôõöùúûüýÿāăąćĉċčďēĕėęěĝğġģĥĩīĭįĵķĺļľńņňōŏőŕŗřśŝşšţťũūŭůűųŵŷźżžơưǎǐǒǔǖǘǚǜǟǡǧǩǫǭǰǵǹǻȁȃȅȇȉȋȍȏȑȓȕȗșțȟȧȩȫȭȯȱȳḁḃḅḇḉḋḍḏḑḓḕḗḙḛḝḟḡḣḥḧḩḫḭḯḱḳḵḷḹḻḽḿṁṃṅṇṉṋṍṏṑṓṕṗṙṛṝṟṡṣṥṧṩṫṭṯṱṳṵṷṹṻṽṿẁẃẅẇẉẋẍẏẑẓẕẖẗẘẙạảấầẩẫậắằẳẵặẹẻẽếềểễệỉịọỏốồổỗộớờởỡợụủứừửữựỳỵỷỹ"
private const val LATIN_TO =
    "aaaaaaceeeeiiiinooooouuuuyyaaaccccdeeeeegggghiiiijklllnnnooorrrssssttuuuuuuwyzzzouaiouuuuuaagkoojgnaaaeeiioorruusthaeooooyabbbcdddddeeeeefghhhhhiikkkllllmmmnnnnoooopprrrrsssssttttuuuuuvvwwwwwxxyzzzhtwyaaaaaaaaaaaaeeeeeeeeiioooooooooooouuuuuuuyyyy"

/**
 * A rough sound-alike key for matching names across trees (SPEC §9.2): [normalizeName] plus
 * spellings of the same sounds in other languages, so Petrovich = Petrović, Jovanovitch =
 * Jovanović, Djurdjevic = Đurđević, Milosz = Miloš, and doubled letters count once.
 */
fun phoneticKey(text: String): String {
    var s = normalizeName(text)
    for ((from, to) in PHONETIC) s = s.replace(from, to)
    val out = StringBuilder(s.length)
    for (c in s) if (out.isEmpty() || out.last() != c || c == ' ') out.append(c)
    return out.toString()
}

private val PHONETIC = listOf(
    "tch" to "c", "tsch" to "c", "sch" to "s", "ch" to "c", "cz" to "c", "sz" to "s", "zh" to "z", "sh" to "s",
    "ts" to "c", "tz" to "c", "ph" to "f", "th" to "t", "ck" to "k", "q" to "k", "w" to "v", "x" to "ks",
    "y" to "i", "ij" to "i", "dz" to "z",
)
