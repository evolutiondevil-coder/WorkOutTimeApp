package bg.evolution.ritam.export

import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.programTitle
import bg.evolution.ritam.data.RideSample
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.sensors.RoutePoint
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Maps the workout clock (which stops during pauses) to wall-clock time, using the times the GPS
 * fixes were taken. Without any (a workout without a route, or saved by version 1.0) it counts
 * from the start.
 */
class WallClock(private val startedAt: Long, route: List<RoutePoint>) {
    private val anchors: List<Pair<Long, Long>> = route.filter { it.wallMs > 0 }.map { it.activeMs to (it.wallMs - it.activeMs) }

    fun at(activeMs: Long): Long {
        if (anchors.isEmpty()) return startedAt + activeMs
        // The offset of the last fix at or before this time; before the first fix, the first one's.
        var lo = 0
        var hi = anchors.size - 1
        var found = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (anchors[mid].first <= activeMs) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return activeMs + anchors[found].second
    }
}

/** Samples taken every few seconds (seconds of workout time to a value), looked up by workout time. */
class SampleLookup<T>(samples: List<Pair<Int, T>>) {
    private val sorted = samples.sortedBy { it.first }

    /** The sample closest to [activeMs], if one is within [maxGapSec]. */
    fun at(activeMs: Long, maxGapSec: Int = 15): T? {
        if (sorted.isEmpty()) return null
        val sec = activeMs / 1000.0
        var best: Pair<Int, T>? = null
        var bestGap = Double.MAX_VALUE
        // Binary search for the insertion point, then look at both neighbours.
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid].first < sec) lo = mid + 1 else hi = mid
        }
        for (i in (lo - 1)..lo) {
            val s = sorted.getOrNull(i) ?: continue
            val gap = kotlin.math.abs(s.first - sec)
            if (gap < bestGap) { bestGap = gap; best = s }
        }
        return best?.takeIf { bestGap <= maxGapSec }?.second
    }
}

/**
 * Writes a workout's route as GPX 1.1, with heart rate and cadence in the Garmin extension and the
 * rider's power beside it, the way Strava reads them.
 */
object Gpx {
    const val MIME = "application/gpx+xml"

    fun fileName(w: WorkoutEntity, zone: ZoneId = ZoneId.systemDefault()): String {
        val kind = when (w.activity) {
            ActivityType.RUN -> "run"
            ActivityType.WALK -> "walk"
            ActivityType.BIKE -> "ride"
            ActivityType.ROPE -> "rope"
            ActivityType.FREE -> "workout"
            ActivityType.BREATH -> "breathing"
            ActivityType.BIO -> "bioenergetics"
        }
        val time = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm").format(Instant.ofEpochMilli(w.startedAt).atZone(zone))
        return "ritam-$kind-$time.gpx"
    }

    fun build(w: WorkoutEntity, route: List<RoutePoint>, heartRate: List<Pair<Int, Int>>, ride: List<RideSample> = emptyList()): String {
        val clock = WallClock(w.startedAt, route)
        val hr = SampleLookup(heartRate)
        val bike = SampleLookup(ride.map { it.sec to it })
        val name = escape(w.program?.let { programTitle(w.activity, it) } ?: w.activity.title)
        val type = when (w.activity) {
            ActivityType.RUN -> "running"
            ActivityType.WALK -> "walking"
            ActivityType.BIKE -> "cycling"
            else -> "workout"
        }
        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
            append("""<gpx version="1.1" creator="Ritam" xmlns="http://www.topografix.com/GPX/1/1" """)
            append("""xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1" """)
            append("""xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" """)
            append("""xsi:schemaLocation="http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd">""").append('\n')
            append("  <metadata><name>").append(name).append("</name><time>").append(time(w.startedAt)).append("</time></metadata>\n")
            append("  <trk>\n    <name>").append(name).append("</name>\n    <type>").append(type).append("</type>\n")
            route.groupBy { it.segment }.toSortedMap().values.forEach { seg ->
                append("    <trkseg>\n")
                for (p in seg) {
                    append("      <trkpt lat=\"").append(coord(p.lat)).append("\" lon=\"").append(coord(p.lon)).append("\">")
                    p.altitude?.let { append("<ele>").append(String.format(Locale.ROOT, "%.1f", it)).append("</ele>") }
                    append("<time>").append(time(if (p.wallMs > 0) p.wallMs else clock.at(p.activeMs))).append("</time>")
                    val bpm = hr.at(p.activeMs)
                    val now = bike.at(p.activeMs)
                    if (bpm != null || now?.power != null || now?.cadence != null) {
                        append("<extensions>")
                        now?.power?.let { append("<power>").append(it).append("</power>") }
                        if (bpm != null || now?.cadence != null) {
                            append("<gpxtpx:TrackPointExtension>")
                            bpm?.let { append("<gpxtpx:hr>").append(it).append("</gpxtpx:hr>") }
                            now?.cadence?.let { append("<gpxtpx:cad>").append(it).append("</gpxtpx:cad>") }
                            append("</gpxtpx:TrackPointExtension>")
                        }
                        append("</extensions>")
                    }
                    append("</trkpt>\n")
                }
                append("    </trkseg>\n")
            }
            append("  </trk>\n</gpx>\n")
        }
    }

    private fun coord(v: Double) = String.format(Locale.ROOT, "%.7f", v)

    private fun time(ms: Long) = Instant.ofEpochMilli(ms).truncatedTo(ChronoUnit.SECONDS).toString()

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
