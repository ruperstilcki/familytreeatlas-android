@file:OptIn(ExperimentalJsExport::class)

package app.familytreeatlas.core

import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport

/** Version of the `tree.json` / `.fta.zip` format this core writes (SPEC §5.3, §8.2). */
const val FORMAT_VERSION: Int = 1

/** The format version this core writes. */
@JsExport
fun formatVersion(): Int = FORMAT_VERSION

/**
 * Whether a file with the given `formatVersion` can be opened. A newer app always reads older
 * versions (SPEC §8.2); a file from a newer app needs an app update.
 */
@JsExport
fun canReadFormat(version: Int): Boolean = version in 1..FORMAT_VERSION
