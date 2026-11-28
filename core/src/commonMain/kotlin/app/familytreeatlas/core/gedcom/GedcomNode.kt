package app.familytreeatlas.core.gedcom

/**
 * One GEDCOM structure: `level [@xref@] TAG [value]` with its substructures. [value] has its
 * `CONT`/`CONC` continuation lines already joined (`CONT` becomes a line break).
 */
data class GedcomNode(
    val tag: String,
    val value: String? = null,
    val xref: String? = null,
    val children: List<GedcomNode> = emptyList(),
) {
    fun child(tag: String): GedcomNode? = children.firstOrNull { it.tag == tag }
    fun childrenOf(tag: String): List<GedcomNode> = children.filter { it.tag == tag }
    fun valueOf(tag: String): String? = child(tag)?.value

    /** The value as a pointer (`@I1@` -> `I1`), or null if it is not one (`@VOID@` too). */
    val pointer: String? get() = value?.trim()?.takeIf { it.length > 2 && it.startsWith("@") && it.endsWith("@") && it != "@VOID@" }?.trim('@')
}

/** Reading and writing GEDCOM lines. */
object GedcomLines {
    private val LINE = Regex("""^\s*(\d+)\s+(?:(@[^@\s]+@)\s+)?(\S+)(?: (.*))?$""")

    /** Problems found while reading, with line numbers. Bad lines are skipped, not fatal. */
    class Result(val records: List<GedcomNode>, val warnings: List<String>)

    fun parse(text: String): Result {
        val warnings = mutableListOf<String>()
        class Building(val level: Int, val tag: String, val xref: String?, var value: String?, val children: MutableList<Building> = mutableListOf()) {
            fun build(): GedcomNode = GedcomNode(tag, value, xref, children.map { it.build() })
        }

        val roots = mutableListOf<Building>()
        val stack = ArrayDeque<Building>()
        var lineNo = 0
        for (raw in text.splitToSequence("\r\n", "\n", "\r")) {
            lineNo++
            if (raw.isBlank()) continue
            val m = LINE.matchEntire(raw.trimEnd('\u0000'))
            if (m == null) {
                warnings += "line $lineNo: not a GEDCOM line"
                continue
            }
            val level = m.groupValues[1].toInt()
            val xref = m.groupValues[2].takeIf { it.isNotEmpty() }?.trim('@')
            val tag = m.groupValues[3]
            val value = m.groups[4]?.value

            while (stack.isNotEmpty() && stack.last().level >= level) stack.removeLast()
            val parent = stack.lastOrNull()
            if (tag == "CONC" || tag == "CONT") {
                if (parent == null) { warnings += "line $lineNo: $tag without a parent"; continue }
                val text = unescape(value.orEmpty())
                parent.value = if (tag == "CONT") parent.value.orEmpty() + "\n" + text else parent.value.orEmpty() + text
                continue
            }
            if (parent == null && level != 0) {
                warnings += "line $lineNo: level $level without a parent"
                continue
            }
            if (parent != null && level > parent.level + 1) warnings += "line $lineNo: level jumps from ${parent.level} to $level"
            val node = Building(level, tag, xref, value?.let { if (it.startsWith("@") && it.endsWith("@")) it else unescape(it) })
            if (parent == null) roots += node else parent.children += node
            stack.addLast(node)
        }
        return Result(roots.map { it.build() }, warnings)
    }

    /** `@@` stands for one `@` in GEDCOM text values. */
    private fun unescape(v: String) = v.replace("@@", "@")

    /**
     * Writes [nodes] starting at [level]. Line breaks become `CONT`, long lines are split with
     * `CONC` (never next to a space, which some programs drop).
     */
    fun write(nodes: List<GedcomNode>, level: Int = 0, out: StringBuilder = StringBuilder()): StringBuilder {
        for (n in nodes) writeNode(n, level, out)
        return out
    }

    private fun writeNode(n: GedcomNode, level: Int, out: StringBuilder) {
        out.append(level).append(' ')
        n.xref?.let { out.append('@').append(it).append("@ ") }
        out.append(n.tag)
        val value = n.value
        if (value != null) {
            val isPointer = value.length > 2 && value.startsWith("@") && value.endsWith("@") && ' ' !in value
            // Only a leading "@" is doubled (GEDCOM 7 rule; also read fine by 5.5.1 readers), so
            // calendar escapes such as "@#DJULIAN@" stay intact.
            val lines = if (isPointer) listOf(value) else value.split("\n").map { if (it.startsWith("@") && !it.startsWith("@#")) "@$it" else it }
            lines.forEachIndexed { i, line ->
                val chunks = split(line)
                if (i == 0) {
                    if (chunks[0].isNotEmpty() || chunks.size > 1) out.append(' ').append(chunks[0])
                } else {
                    out.append('\n').append(level + 1).append(" CONT")
                    if (chunks[0].isNotEmpty()) out.append(' ').append(chunks[0])
                }
                for (c in chunks.drop(1)) out.append('\n').append(level + 1).append(" CONC ").append(c)
            }
        }
        out.append('\n')
        write(n.children, level + 1, out)
    }

    private const val MAX = 200

    private fun split(line: String): List<String> {
        if (line.length <= MAX) return listOf(line)
        val parts = mutableListOf<String>()
        var rest = line
        while (rest.length > MAX) {
            var at = MAX
            // Do not split next to a space or inside a surrogate pair.
            while (at > MAX / 2 && (rest[at - 1] == ' ' || rest[at] == ' ' || rest[at - 1].isHighSurrogate())) at--
            parts += rest.substring(0, at)
            rest = rest.substring(at)
        }
        parts += rest
        return parts
    }
}
