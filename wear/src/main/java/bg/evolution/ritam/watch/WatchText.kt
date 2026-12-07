package bg.evolution.ritam.watch

import java.util.Locale

/** The watch speaks the watch's language: Bulgarian on a Bulgarian watch, English on any other. */
internal val watchIsBulgarian: Boolean get() = Locale.getDefault().language == "bg"

/** The text in the watch's language: Bulgarian first, English second. */
internal fun tr(bg: String, en: String): String = if (watchIsBulgarian) bg else en
