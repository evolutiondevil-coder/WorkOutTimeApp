package bg.evolution.ritam.sensors

/**
 * The whole route in at most [maxPoints] points, for the live map. Points closer together than a
 * step are skipped; when the route grows too long, every second point goes and the step doubles.
 * So a marathon draws as quickly as a walk round the block.
 */
class RouteSketch(private val maxPoints: Int = 400, private var stepM: Double = 5.0) {
    private val kept = ArrayList<RoutePoint>()
    private var tip: RoutePoint? = null

    fun add(p: RoutePoint) {
        val last = kept.lastOrNull()
        if (last == null || last.segment != p.segment || Geo.distance(last.lat, last.lon, p.lat, p.lon) >= stepM) {
            // Where a pause began stays on the map, even close to the point before it.
            tip?.let { t -> if (last != null && last.segment != p.segment && t !== last) kept += t }
            kept += p
        }
        tip = p
        if (kept.size > maxPoints) thin()
    }

    /** The points so far, always ending where the runner is now. */
    fun points(): List<RoutePoint> {
        val t = tip ?: return emptyList()
        return if (kept.last() === t) kept.toList() else kept + t
    }

    private fun thin() {
        stepM *= 2
        val all = kept.toList()
        kept.clear()
        all.forEachIndexed { i, p ->
            val edge = i == 0 || i == all.lastIndex || all[i - 1].segment != p.segment || all[i + 1].segment != p.segment
            if (edge || i % 2 == 0) kept += p
        }
    }
}
