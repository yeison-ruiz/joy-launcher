package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Sin ruta: por cuál calle vas. Como los navegadores de verdad, no mira solo la calle más cercana.
 *  1. Lleva a la vez varios caminos posibles, y cada uno avanza POR LAS CALLES lo que tú avanzaste.
 *  2. Con cada lectura gana el que mejor explica todo el recorrido, no solo ese punto. Pasar a la calle
 *     paralela exige haber llegado hasta una esquina, volteado y andado hasta allá: un GPS corrido no basta.
 *  3. La flecha cambia de camino solo si el otro le gana con claridad.
 *  4. Quieto, la flecha no se mueve.
 */
object RoadMatcher {
    private class Line(val pts: List<DoubleArray>, val single: Boolean)

    /**
     * Un camino posible: vas en [e], a [s] metros de su inicio. [cost]: qué tan mal explica el recorrido.
     * ([ox], [oy]): cuánto estaría corrido el GPS si fueras por aquí. Un GPS corrido siempre igual es normal;
     * que el corrido cambie de golpe quiere decir que no vas por este camino.
     */
    private class Path(val e: RoadGraph.Edge, val s: Double, val cost: Double, val shown: Boolean, val ox: Double, val oy: Double)

    private val cache = LinkedHashMap<String, Line>()
    private var graph: RoadGraph? = null
    private var paths: List<Path> = emptyList()
    private var best: Path? = null
    private var snapAt = 0L
    private var stepAt = 0L        // última lectura que sí se usó (quieto no se usan)
    private var rawLat = 0.0
    private var rawLng = 0.0
    private var lostSince = 0L

    /** La red de calles de alrededor (también sirve para centrar la ruta en la calle). */
    val roads: RoadGraph? @Synchronized get() = graph

    /** Cuántas calles hay en memoria. */
    val roadCount: Int @Synchronized get() = cache.size

    // La ruta puesta. Es una pista (lo normal es que la sigas), no una orden: si vas por otra calle, gana la otra calle
    private var route: RouteGeometry? = null
    private val onRoute = HashMap<RoadGraph.Edge, Boolean>()
    private var routeAt = 0.0
    /** [along]: por qué metro de la ruta vas; solo se mira ese pedazo, para que un viaje largo no pese. */
    @Synchronized fun follow(r: RouteGeometry?, along: Double = 0.0) { if (r !== route) { route = r; onRoute.clear() }; routeAt = along }
    private fun planned(g: RoadGraph, e: RoadGraph.Edge): Boolean {
        val r = route ?: return false
        return onRoute.getOrPut(e) {
            val n = 1 + (e.len / 25).toInt().coerceAtMost(12)
            (0 until n).all { k -> val s = e.len * (k + .5) / n; r.near(g.at(e.x(s), e.y(s)), routeAt - 600, routeAt + 2500, routeAt, e.heading.toFloat())?.let { it.offRouteMeters < 15 && RoadGraph.turn(it.bearing.toDouble(), e.heading) < 40 } ?: false }
        }
    }

    @Volatile var status: String = "Flecha: esperando GPS"

    /** Agrega calles del mapa a la memoria (se olvidan las lejanas) y rearma la red. */
    fun addLines(lines: List<List<DoubleArray>>, lat: Double, lng: Double, single: Set<Int> = emptySet()) {
        val near: List<Line>
        synchronized(this) {
            var fresh = false
            for ((i, pts) in lines.withIndex()) {
                if (pts.size < 2) continue
                val a = pts.first(); val b = pts.last()
                val key = "${(a[0] * 1e5).toInt()},${(a[1] * 1e5).toInt()}|${(b[0] * 1e5).toInt()},${(b[1] * 1e5).toInt()}|${pts.size}"
                if (!cache.containsKey(key)) { cache[key] = Line(pts, i in single); fresh = true }
            }
            if (cache.size > 600) {
                val it = cache.entries.iterator()
                while (it.hasNext() && cache.size > 400) {
                    val p = it.next().value.pts[0]
                    if (meters(lat, lng, p[0], p[1]) > 700) it.remove()
                }
            }
            val g = graph
            if (g != null && !fresh && meters(lat, lng, g.lat0, g.lng0) < 200) return
            near = cache.values.filter { l -> l.pts.any { meters(lat, lng, it[0], it[1]) < 450 } }
        }
        val g = RoadGraph(near.map { it.pts }, lat, lng, near.indices.filterTo(HashSet()) { near[it].single })      // fuera del candado: la flecha no espera
        synchronized(this) { move(g) }
    }

    /** Pasa los caminos que se venían siguiendo a la red nueva. */
    private fun move(g: RoadGraph) {
        val old = graph
        graph = g; onRoute.clear()
        if (old == null) return
        fun same(p: Path): Path? {
            val at = old.at(p.e.x(p.s), p.e.y(p.s)); val x = g.x(at.longitude); val y = g.y(at.latitude)
            return g.near(x, y, 4.0).flatMap { listOf(it, it.back) }.filter { RoadGraph.turn(it.heading, p.e.heading) < 35 }
                .minByOrNull { val s = it.project(x, y); hypot(it.x(s) - x, it.y(s) - y) }?.let { Path(it, it.project(x, y), p.cost, p.shown, p.ox, p.oy) }
        }
        paths = paths.mapNotNull(::same)
        best = best?.let(::same)
    }

    private var readAt = 0L
    private var readAs: Pair<LatLng, Double>? = null
    /** Igual que [match], pero la misma lectura solo se cuenta una vez: la preguntan la ruta y el mapa. */
    @Synchronized fun read(lat: Double, lng: Double, accuracy: Float, speed: Float, bearing: Float?, at: Long): Pair<LatLng, Double>? {
        readAs?.let { if (at == readAt) return it }
        return match(lat, lng, accuracy, speed, bearing, at).also { readAt = at; readAs = it }
    }

    /** En qué calle vas ahora mismo y para dónde. null: no se sabe. De aquí debe salir una ruta nueva, no del GPS crudo. */
    @Synchronized fun now(): Pair<LatLng, Double>? { val g = graph ?: return null; return best?.let { here(g, it) } }

    /**
     * @param speed m/s (0 si estás quieto)  @param bearing rumbo del GPS si vas andando
     * @return posición en la calle y rumbo de la calle, o null para usar el GPS tal cual
     */
    @Synchronized fun match(lat: Double, lng: Double, accuracy: Float, speed: Float, bearing: Float?, now: Long): Pair<LatLng, Double>? {
        val g = graph
        if (g == null || g.size == 0) { status = "Flecha: el mapa aún no cargó las calles"; return null }
        val moving = speed > 1.5f
        val raw = meters(lat, lng, rawLat, rawLng)
        val cur = best
        // Quieto: la flecha se queda donde estaba (salvo que el GPS se haya ido lejos)
        if (cur != null && !moving && raw < maxOf(25.0, accuracy * 2.5)) {
            snapAt = now
            status = "Flecha quieta sobre la calle ✔"
            return here(g, cur)
        }
        val dt = ((now - snapAt) / 1000.0).coerceIn(0.2, 10.0)
        // Mucho rato sin saber de ti: lo de antes ya no dice nada
        if (cur != null && now - snapAt > 12_000) reset()
        val x = g.x(lng); val y = g.y(lat)
        val sigma = (accuracy * 0.8).coerceIn(14.0, 28.0)      // menos de 14 no se le cree, diga lo que diga
        // El GPS de la pantalla dice "5 m de error" y va a 40 o 80 (grabado el 30 de diciembre): si se cree en él, el carro se suelta de la calle
        val reach = if (g.near(x, y, 35.0).isEmpty()) RoadGraph.GRID else maxOf(35.0, minOf(sigma * 2.6, 70.0))
        val travel = if (moving) speed * dt else minOf(raw, 60.0)

        // Lo corrido del GPS dura unos 25 s. Si estuviste quieto en un semáforo, al arrancar ya puede ser otro
        val keep = Math.exp(-((now - stepAt) / 1000.0).coerceIn(0.2, 300.0) / 25.0)
        val shake = 3.0 + sigma * Math.sqrt(1 - keep * keep) + (if (moving) 0.1 * travel else 0.0)
        /** Qué tan raro sería el GPS si estuvieras ahí. [p]: de dónde vienes (null: camino nuevo). */
        fun fits(e: RoadGraph.Edge, s: Double, p: Path?): Double {
            val ox = x - e.x(s); val oy = y - e.y(s)
            val off = hypot(ox, oy); val d = off / sigma
            var c = minOf(0.5 * d * d, 8.0) * (if (p == null) 1.0 else SIZE)
            // Corrido media cuadra es normal; insistir en una calle a 100 m del GPS, no (viaje del 1 de enero)
            if (p != null && off > FAR) c += minOf((off - FAR) / 5, 4.0)
            if (p != null) { val i = hypot(ox - keep * p.ox, oy - keep * p.oy) / shake; c += minOf(0.5 * i * i, 9.0) }
            // Seguir en contravía no cuadra, y cada vez menos: en doble calzada, la tuya
            if (e.against && moving) c += AGAINST
            if (bearing != null && moving) {
                val a = RoadGraph.turn(e.heading, bearing.toDouble()) / (if (accuracy <= 15f) 28.0 else 40.0)
                c += minOf(0.5 * a * a, 5.0) * 0.6
            }
            return c
        }

        val next = HashMap<RoadGraph.Edge, Path>()
        fun offer(p: Path) {
            val o = next[p.e]
            // Dos que llegaron al mismo tramo: queda el mejor
            if (o == null || p.cost < o.cost) next[p.e] = if (o != null && o.shown && !p.shown && o.cost - p.cost < 0.5) o else p
            else if (p.shown && !o.shown && p.cost - o.cost < 0.5) next[p.e] = p
        }
        val beta = 4.0 + 0.25 * travel
        val far = travel * 1.6 + 14
        for (p in paths) {
            // Dónde estarías si el GPS sigue corrido igual que hace un momento
            val tx = x - keep * p.ox; val ty = y - keep * p.oy
            fun add(e: RoadGraph.Edge, s: Double, c: Double) = offer(Path(e, s, p.cost + c + fits(e, s, p), p.shown, x - e.x(s), y - e.y(s)))
            // Avanza por las calles, abriéndose en cada esquina
            fun walk(e: RoadGraph.Edge, done: Double, extra: Double, depth: Int) {
                val lo = maxOf(0.0, done)                 // metros ya andados al entrar a este tramo
                val s0 = if (done < 0) -done else 0.0     // por dónde se entra (solo el primero)
                val sg = e.project(tx, ty)
                val dg = done + sg                        // andado si estás donde dice el GPS
                val w = 1 / (beta * beta); val v = 1 / (shake * shake)
                val d = ((travel * w + dg * v) / (w + v)).coerceIn(lo, maxOf(lo, minOf(done + e.len, far)))
                val s = (d - done).coerceIn(s0, e.len)
                val gap = (d - travel) / beta
                add(e, s, extra + 0.5 * gap * gap)
                val end = done + e.len
                if (end >= far || depth >= 12) return
                val leaves = route != null && planned(g, e) && g.from(e).any { it !== e.back && planned(g, it) }
                for (n in g.from(e)) {
                    if (n === e.back) continue
                    val t = RoadGraph.turn(e.heading, n.heading)
                    walk(n, end, extra + (if (t < 45) 0.0 else if (t < 135) 0.7 else 3.0) + (if (n.against && !e.against) WRONG else 0.0) + (if (leaves && !planned(g, n)) DETOUR else 0.0), depth + 1)
                }
            }
            walk(p.e, -p.s, 0.0, 0)
            // Devolverse en plena calle: raro, pero pasa
            if (moving) { val b = p.e.back; add(b, b.project(tx, ty), 6.0) }
        }
        // Calles cercanas al GPS sin camino que llegue a ellas: por si se venía mal, o faltaba un pedazo del mapa
        // Si el GPS quedó lejísimos de la calle que llevas (más de lo que alcanzaste a andar), es más fácil creer que era otra
        val wrong = cur != null && hypot(x - cur.e.x(cur.s), y - cur.e.y(cur.s)) - travel > FAR
        val birth = if (paths.isEmpty()) 0.0 else paths.minOf { it.cost } + (if (wrong) REBIRTH else BIRTH)
        val around = g.near(x, y, reach)
        for (e in around) for (o in listOf(e, e.back)) { val s = o.project(x, y); offer(Path(o, s, birth + fits(o, s, null) + (if (o.against) WRONG else 0.0) + (if (route != null && !planned(g, o)) DETOUR else 0.0), false, x - o.x(s), y - o.y(s))) }

        if (around.isEmpty()) {
            if (lostSince == 0L) lostSince = now
            // Parqueadero, finca, calle que el mapa no tiene: unos segundos sigue por la calle y luego se suelta
            if (now - lostSince >= 8000 || next.isEmpty()) {
                reset(); lostSince = now
                status = "Flecha: no hay calle a menos de ${reach.toInt()} m (GPS con ${accuracy.toInt()} m de error)"
                return null
            }
        } else lostSince = 0L

        if (next.isEmpty()) return null
        val low = next.values.minOf { it.cost }
        val kept = next.values.filter { it.cost < low + 14 }.sortedBy { it.cost }.take(28)
        val top = kept.first()
        val mine = kept.firstOrNull { it.shown }
        // Cambia de camino solo si el otro gana con claridad, o si es la misma calle (otro pedazo del mapa)
        val pick = if (mine == null || top.cost + SWITCH < mine.cost || close(top, mine)) top else mine
        paths = kept.map { Path(it.e, it.s, it.cost - low, it === pick, it.ox, it.oy) }
        best = paths[kept.indexOf(pick)]
        snapAt = now; stepAt = now; rawLat = lat; rawLng = lng
        status = "Flecha pegada a la calle ✔ ($roadCount calles en memoria)"
        return here(g, best!!)
    }

    private fun close(a: Path, b: Path) = hypot(a.e.x(a.s) - b.e.x(b.s), a.e.y(a.s) - b.e.y(b.s)) < 6 && RoadGraph.turn(a.e.heading, b.e.heading) < 30
    private fun here(g: RoadGraph, p: Path) = g.at(p.e.x(p.s), p.e.y(p.s)) to p.e.heading

    /** Por dónde se va de [from] (donde está dibujado el carro) a [to], sin salirse de las calles. null: no hay camino corto. */
    fun way(from: LatLng, heading: Double, to: LatLng, toHeading: Double): List<LatLng>? = roads?.let { StreetWay.between(it, from, heading, to, toHeading) }

    @Synchronized fun reset() { paths = emptyList(); best = null; lostSince = 0L }

    /** Dónde estarás [meters] más adelante siguiendo derecho por la calle; en una esquina sin "derecho", espera ahí. */
    @Synchronized fun ahead(meters: Double): Pair<LatLng, Double>? {
        val g = graph ?: return null
        val p = best ?: return null
        var e = p.e; var s = p.s; var left = meters
        while (s + left > e.len) {
            left -= e.len - s
            val exits = g.from(e).filter { it !== e.back }
            val n = exits.minByOrNull { RoadGraph.turn(e.heading, it.heading) }
            // Si la calle dobla y no hay otra salida, se dobla con ella
            if (n == null || (exits.size > 1 && RoadGraph.turn(e.heading, n.heading) > 50)) { s = e.len; left = 0.0; break }
            e = n; s = 0.0
        }
        s += left
        return g.at(e.x(s), e.y(s)) to e.heading
    }

    /** Solo para pruebas: olvida todas las calles. */
    @Synchronized internal fun clearAll() { cache.clear(); graph = null; route = null; readAs = null; onRoute.clear(); snapAt = 0L; rawLat = 0.0; rawLng = 0.0; reset() }

    private fun meters(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Double {
        val kx = 111_320.0 * cos(Math.toRadians(aLat))
        val dx = (bLng - aLng) * kx; val dy = (bLat - aLat) * 110_540.0
        return sqrt(dx * dx + dy * dy)
    }

    private const val BIRTH = 16.0    // qué tan difícil es creer que vas por una calle a la que no había cómo llegar
    private const val REBIRTH = 8.0
    private const val FAR = 60.0      // metros
    private const val SWITCH = 1.0
    private const val WRONG = 4.0     // meterse en contravía
    private const val AGAINST = 0.8
    private const val DETOUR = 6.0    // no coger por donde dice la ruta
    private const val SIZE = 0.1
}
