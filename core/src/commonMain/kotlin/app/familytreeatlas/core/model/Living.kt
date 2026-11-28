package app.familytreeatlas.core.model

/** A person born less than this many years ago, with no death, counts as living (SPEC §5.2). */
const val LIVING_MAX_AGE = 100

/**
 * Whether [person] counts as living, which hides them in exports (SPEC §5.2, §8.4).
 *
 * - The user's own choice ([Person.living]) always wins.
 * - A death or burial event means not living.
 * - Otherwise the person is living if born less than [LIVING_MAX_AGE] years ago. Every dated
 *   event bounds the birth year from above (nobody has events before birth), so the earliest
 *   one is used; normally that is the birth itself.
 * - With no dated events at all, the person counts as living.
 *
 * Uncertain dates are read as late as they can be ([GenDate.latestYear]), so in doubt a person
 * is treated as living. Hiding someone too many is better than showing a living person.
 *
 * @param events the person's events; events of other records and deleted ones are skipped.
 */
fun isLiving(person: Person, events: Iterable<Event>, currentYear: Int): Boolean {
    person.living?.let { return it }

    val own = events.filter { it.ownerId == person.id && !it.deleted }
    if (own.any { it.type == EventType.DEATH || it.type == EventType.BURIAL }) return false

    val bornAtLatest = own.mapNotNull { it.date?.latestYear }.minOrNull() ?: return true
    return currentYear - bornAtLatest < LIVING_MAX_AGE
}
