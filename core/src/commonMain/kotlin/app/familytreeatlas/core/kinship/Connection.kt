package app.familytreeatlas.core.kinship

import app.familytreeatlas.core.model.Pedigree
import app.familytreeatlas.core.model.TreeIndex

/** Who the next person on a connection path is to the person before (SPEC §6). */
enum class StepKind {
    /** Father or mother of the previous person. */
    PARENT,

    /** Son or daughter. */
    CHILD,

    /** Partner in a family. */
    SPOUSE,

    /** Brother or sister: a child of the same family. */
    SIBLING,
}

/** One step of a path: [toId] is the [kind] of [fromId], through [familyId]. */
data class ConnectionStep(val fromId: String, val toId: String, val kind: StepKind, val familyId: String)

/** A link between a person and a family: as one of its partners, or as one of its children. */
data class ConnectionEdge(val personId: String, val familyId: String, val asChild: Boolean)

/**
 * How the chosen people are connected (SPEC §6): the people and families on the shortest paths
 * between them. [edges] form a tree over persons and families. Kumstva do not count.
 */
data class Connection(
    /** The chosen people that are in the tree, in the order they were chosen. */
    val selected: List<String>,
    /** People on the connecting paths, chosen people included. */
    val personIds: Set<String>,
    val familyIds: Set<String>,
    val edges: List<ConnectionEdge>,
    /** Chosen people with no path to the others (outside the group with the most chosen people). */
    val unconnected: List<String>,
    /** The path step by step, when exactly two chosen people are connected; otherwise empty. */
    val steps: List<ConnectionStep>,
) {
    companion object {
        val EMPTY = Connection(emptyList(), emptySet(), emptySet(), emptyList(), emptyList(), emptyList())
    }
}

object Connections {
    /**
     * Connects [selected] people through parents, children and partners. Two people get a shortest
     * path. More people get a small tree: each next person joins by the shortest path to the people
     * already connected.
     */
    fun find(index: TreeIndex, selected: List<String>): Connection {
        val chosen = selected.filter { it in index.persons }.distinct()
        if (chosen.isEmpty()) return Connection.EMPTY
        val graph = Graph(index)

        // Group the chosen people by what they can reach; the biggest group is connected.
        val groups = mutableListOf<List<String>>()
        val grouped = HashSet<String>()
        for (id in chosen) {
            if (id in grouped) continue
            val reach = graph.reachable(Node(id, family = false))
            val group = chosen.filter { it !in grouped && Node(it, family = false) in reach }
            grouped += group
            groups += group
        }
        val main = groups.maxBy { it.size }
        val unconnected = chosen.filter { it !in main }

        val nodes = LinkedHashSet<Node>().apply { add(Node(main.first(), family = false)) }
        val edges = mutableListOf<ConnectionEdge>()
        val remaining = LinkedHashSet(main.drop(1).map { Node(it, family = false) })
        var lastPath: List<Pair<Node, Boolean>> = emptyList()
        while (remaining.isNotEmpty()) {
            val path = graph.nearest(nodes, remaining) ?: break
            lastPath = path
            for (i in 1 until path.size) {
                val (a, _) = path[i - 1]
                val (b, asChild) = path[i]
                val person = if (a.family) b else a
                val family = if (a.family) a else b
                edges += ConnectionEdge(person.id, family.id, asChild)
            }
            path.forEach { (n, _) -> nodes += n; remaining -= n }
        }
        val steps = if (main.size == 2) steps(lastPath) else emptyList()
        return Connection(
            selected = chosen,
            personIds = nodes.filter { !it.family }.mapTo(LinkedHashSet()) { it.id },
            familyIds = nodes.filter { it.family }.mapTo(LinkedHashSet()) { it.id },
            edges = edges,
            unconnected = unconnected,
            steps = steps,
        )
    }

    /** Steps of a person–family–person path; each node carries how it is linked to the one before. */
    private fun steps(path: List<Pair<Node, Boolean>>): List<ConnectionStep> =
        (2 until path.size step 2).map { i ->
            val from = path[i - 2].first
            val (family, fromIsChild) = path[i - 1]
            val (to, toIsChild) = path[i]
            val kind = when {
                fromIsChild && toIsChild -> StepKind.SIBLING
                fromIsChild -> StepKind.PARENT
                toIsChild -> StepKind.CHILD
                else -> StepKind.SPOUSE
            }
            ConnectionStep(from.id, to.id, kind, family.id)
        }
}

private data class Node(val id: String, val family: Boolean)

/** Persons and families as one graph: a person is linked to the families they are a partner or a child in. */
private class Graph(private val index: TreeIndex) {
    /** Neighbours, each with whether the person of that link is a child of its family. */
    private val cache = HashMap<Node, List<Pair<Node, Boolean>>>()

    fun links(n: Node): List<Pair<Node, Boolean>> = cache.getOrPut(n) {
        if (n.family) {
            val f = index.families[n.id] ?: return@getOrPut emptyList()
            val partners = listOfNotNull(f.partner1Id, f.partner2Id).distinct().filter { it in index.persons }
            partners.map { Node(it, family = false) to false } +
                index.children(f.id).map { Node(it.id, family = false) to true }
        } else {
            // The birth family first, so that ties prefer blood relatives.
            val asChild = index.parentLinks(n.id).sortedBy { it.pedigree != Pedigree.BIRTH }.map { Node(it.familyId, family = true) to true }
            asChild + index.familiesAsPartner(n.id).map { Node(it.id, family = true) to false }
        }
    }

    fun reachable(start: Node): Set<Node> {
        val seen = HashSet<Node>().apply { add(start) }
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            for ((next, _) in links(queue.removeFirst())) if (seen.add(next)) queue.addLast(next)
        }
        return seen
    }

    /**
     * The shortest path from any of [sources] to the nearest of [targets], starting at the source.
     * Each node carries whether its link to the node before is a child link.
     */
    fun nearest(sources: Collection<Node>, targets: Set<Node>): List<Pair<Node, Boolean>>? {
        val previous = HashMap<Node, Pair<Node, Boolean>?>()
        val queue = ArrayDeque<Node>()
        for (s in sources) { previous[s] = null; queue.addLast(s) }
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            if (n in targets) {
                val path = ArrayList<Node>()
                var cur: Node? = n
                while (cur != null) { path += cur; cur = previous[cur]?.first }
                path.reverse()
                return path.map { node -> node to (previous[node]?.second ?: false) }
            }
            for ((next, asChild) in links(n)) {
                if (next !in previous) { previous[next] = n to asChild; queue.addLast(next) }
            }
        }
        return null
    }
}
