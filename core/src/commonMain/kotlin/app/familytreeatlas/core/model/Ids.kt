package app.familytreeatlas.core.model

import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A new record ID: a random UUID v4 as lowercase text, e.g. `3f2c9a1e-…`. */
@OptIn(ExperimentalUuidApi::class)
fun newId(): String = Uuid.random().toString()

/** The current time as a [canonical timestamp][formatTimestamp]. */
@OptIn(ExperimentalTime::class)
fun nowTimestamp(): String = formatTimestamp(Clock.System.now().toEpochMilliseconds())

/**
 * Formats a time as ISO 8601 UTC with exactly millisecond precision: `2026-11-28T10:15:00.000Z`.
 *
 * Every timestamp has the same width, so comparing the strings gives the same order as
 * comparing the times. Sync relies on this ("newer `updatedAt` wins", SPEC §7).
 */
fun formatTimestamp(epochMillis: Long): String {
    val days = epochMillis.floorDiv(MILLIS_PER_DAY)
    val millisOfDay = epochMillis - days * MILLIS_PER_DAY

    // Days since 1970-01-01 to a proleptic Gregorian date (H. Hinnant, "civil_from_days").
    val z = days + 719_468
    val era = z.floorDiv(146_097L)
    val dayOfEra = z - era * 146_097
    val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val mp = (5 * dayOfYear + 2) / 153
    val day = dayOfYear - (153 * mp + 2) / 5 + 1
    val month = if (mp < 10) mp + 3 else mp - 9
    val year = yearOfEra + era * 400 + if (month <= 2) 1 else 0

    val hour = millisOfDay / 3_600_000
    val minute = millisOfDay / 60_000 % 60
    val second = millisOfDay / 1_000 % 60
    val millis = millisOfDay % 1_000

    return buildString {
        append(year.pad(4)).append('-').append(month.pad(2)).append('-').append(day.pad(2))
        append('T').append(hour.pad(2)).append(':').append(minute.pad(2)).append(':').append(second.pad(2))
        append('.').append(millis.pad(3)).append('Z')
    }
}

private const val MILLIS_PER_DAY = 86_400_000L

private fun Long.pad(width: Int): String = toString().padStart(width, '0')
