package app.familytreeatlas.core.chart

import app.familytreeatlas.core.layout.Branch
import app.familytreeatlas.core.layout.LayoutMode
import app.familytreeatlas.core.layout.LayoutStyle
import app.familytreeatlas.core.layout.TreeLayout
import app.familytreeatlas.core.layout.TreeLayouts
import app.familytreeatlas.core.model.TreeIndex

/** What part of the tree a visual export shows (SPEC §8.3). */
sealed interface ChartScope {
    /** Everyone. */
    data object WholeTree : ChartScope

    /** Ancestors of a person; [generations] null means all. */
    data class Ancestors(val personId: String, val generations: Int? = null) : ChartScope

    /** Descendants of a person; [generations] null means all. */
    data class Descendants(val personId: String, val generations: Int? = null) : ChartScope

    /** [generations] up and down from a person (both directions). */
    data class Generations(val personId: String, val generations: Int) : ChartScope

    /** One parent's line of ancestors (father's or mother's side). */
    data class BranchOf(val personId: String, val branch: Branch, val generations: Int? = null) : ChartScope

    /** The layout for this scope. */
    fun layout(index: TreeIndex, style: LayoutStyle = LayoutStyle()): TreeLayout {
        val all = TreeLayouts.ALL_GENERATIONS
        return when (this) {
            WholeTree -> TreeLayouts.wholeTree(index, style)
            is Ancestors -> TreeLayouts.layout(index, personId, LayoutMode.ANCESTORS, generations ?: all, 0, style)
            is Descendants -> TreeLayouts.layout(index, personId, LayoutMode.DESCENDANTS, 0, generations ?: all, style)
            is Generations -> TreeLayouts.layout(index, personId, LayoutMode.HOURGLASS, generations, generations, style)
            is BranchOf -> TreeLayouts.layout(index, personId, LayoutMode.ANCESTORS, generations ?: all, 0, style, branch)
        }
    }

    /** The person the chart is about, if any (highlighted in the chart). */
    val focusId: String?
        get() = when (this) {
            WholeTree -> null
            is Ancestors -> personId
            is Descendants -> personId
            is Generations -> personId
            is BranchOf -> personId
        }
}
