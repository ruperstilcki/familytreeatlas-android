package app.familytreeatlas.core.text

import app.familytreeatlas.core.model.Person

/**
 * Finds persons by name (SPEC §6). Every word of the query must be the start of a word in the
 * person's names (given, surname, birth surname, nickname), after [normalizeName], so Cyrillic,
 * Latin and text without diacritics all match. Whole-word matches rank above prefixes.
 * Deleted persons are skipped.
 */
fun searchPersons(persons: Iterable<Person>, query: String, limit: Int = 100): List<Person> {
    val terms = normalizeName(query).split(' ').filter { it.isNotEmpty() }
    if (terms.isEmpty()) return emptyList()

    return persons.asSequence()
        .filter { !it.deleted }
        .mapNotNull { person ->
            val words = searchWords(person)
            var score = 0
            for (term in terms) {
                score += when {
                    words.any { it == term } -> 2
                    words.any { it.startsWith(term) } -> 1
                    else -> return@mapNotNull null
                }
            }
            person to score
        }
        .sortedWith(
            compareByDescending<Pair<Person, Int>> { it.second }
                .thenBy { normalizeName(it.first.surname.orEmpty()) }
                .thenBy { normalizeName(it.first.givenNames.orEmpty()) },
        )
        .take(limit)
        .map { it.first }
        .toList()
}

private fun searchWords(p: Person): List<String> =
    listOfNotNull(p.givenNames, p.surname, p.birthSurname, p.nickname)
        .flatMap { normalizeName(it).split(' ') }
        .filter { it.isNotEmpty() }
