package app.familytreeatlas.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.familytreeatlas.core.geo.LatLng
import app.familytreeatlas.core.geo.formatCoordinates
import app.familytreeatlas.core.model.Place

/** The place's coordinates, when it has them. */
val Place.point: LatLng?
    get() {
        val lat = lat ?: return null
        val lng = lng ?: return null
        return LatLng(lat, lng)
    }

/**
 * A Google Maps link: a pin at [point], or a search for [query] when there is no point. A link
 * (not the Maps SDK) needs no API key and no internet permission; it opens the Google Maps app,
 * or the browser when the app is not installed.
 */
fun googleMapsUri(point: LatLng?, query: String): Uri =
    Uri.parse("https://www.google.com/maps/search/").buildUpon()
        .appendQueryParameter("api", "1")
        .appendQueryParameter("query", point?.let { formatCoordinates(it).replace(" ", "") } ?: query.trim())
        .build()

/** Opens [googleMapsUri]; `false` when nothing on the phone can open it. */
fun openInGoogleMaps(context: Context, point: LatLng?, query: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, googleMapsUri(point, query)))
    true
} catch (_: ActivityNotFoundException) {
    false
}
