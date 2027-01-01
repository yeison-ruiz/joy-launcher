package com.yeison.joylauncher.data

import android.content.Context
import com.google.android.gms.maps.model.LatLng
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/**
 * La red de vías de Quindío y Risaralda dentro de la app, para sacar la ruta cuando no hay internet.
 * No sabe de trancones ni de cierres: los tiempos son de una vía normal. Con internet manda siempre la ruta de Google.
 */
class OfflineRoads(input: InputStream) {
    private val names: Array<String>
    private val nLat: IntArray; private val nLng: IntArray
    private val a: IntArray; private val b: IntArray; private val flags: ByteArray; private val kmh: ByteArray; private val extra: ByteArray; private val name: IntArray
    private val ptAt: IntArray; private val pLat: IntArray; private val pLng: IntArray      // todos los puntos de cada tramo, de a hasta b
    private val outAt: IntArray; private val outs: IntArray                                  // tramos que salen de cada esquina (tramo*2 + sentido)
    private val meters: FloatArray
    private val bans = HashMap<Long, Boolean>()          // (llega, sale) → prohibido
    private val only = HashMap<Int, IntArray>()          // de este tramo, en esta punta, solo se puede seguir por estos

    init {
        val d = input.readBytes(); var p = 0
        fun u(): Int { var r = 0; var s = 0; while (true) { val x = d[p++].toInt(); r = r or ((x and 127) shl s); if (x >= 0) return r; s += 7 } }
        fun z(): Int { val x = u(); return (x ushr 1) xor -(x and 1) }
        names = Array(u()) { val n = u(); String(d, p, n, Charsets.UTF_8).also { p += n } }
        val n = u(); nLat = IntArray(n); nLng = IntArray(n); var x = 0; var y = 0
        for (i in 0 until n) { x += z(); y += z(); nLat[i] = x; nLng[i] = y }
        val m = u(); a = IntArray(m); b = IntArray(m); flags = ByteArray(m); kmh = ByteArray(m); extra = ByteArray(m); name = IntArray(m); ptAt = IntArray(m + 1); meters = FloatArray(m)
        var la = IntArray(m * 6); var lo = IntArray(m * 6); var k = 0; var l = 0
        fun put(i: Int, j: Int) { if (k == la.size) { la = la.copyOf(k * 3 / 2); lo = lo.copyOf(k * 3 / 2) }; la[k] = i; lo[k++] = j }
        for (e in 0 until m) {
            l += u(); a[e] = l; b[e] = l + z(); flags[e] = d[p++]; kmh[e] = d[p++]; extra[e] = d[p++]; name[e] = u()
            ptAt[e] = k; var i = nLat[a[e]]; var j = nLng[a[e]]; put(i, j)
            repeat(u()) { i += z(); j += z(); put(i, j) }
            put(nLat[b[e]], nLng[b[e]])
        }
        ptAt[m] = k; pLat = la.copyOf(k); pLng = lo.copyOf(k)
        for (e in 0 until m) { var s = 0.0; for (i in ptAt[e] until ptAt[e + 1] - 1) s += gap(pLat[i], pLng[i], pLat[i + 1], pLng[i + 1]); meters[e] = maxOf(s, 0.5).toFloat() }
        // Salidas de cada esquina, sin las que van en contravía
        outAt = IntArray(n + 1)
        for (e in 0 until m) { outAt[a[e] + 1]++; if (!oneWay(e)) outAt[b[e] + 1]++ }
        for (i in 0 until n) outAt[i + 1] += outAt[i]
        outs = IntArray(outAt[n]); val at = outAt.copyOf()
        for (e in 0 until m) { outs[at[a[e]]++] = e * 2; if (!oneWay(e)) outs[at[b[e]]++] = e * 2 + 1 }
        l = 0
        repeat(u()) {
            l += u(); val v = u(); val t = u(); val must = d[p++].toInt() == 1
            val s = if (b[l] == v) l * 2 else l * 2 + 1; val o = if (a[t] == v) t * 2 else t * 2 + 1
            if (must) only[s] = (only[s] ?: IntArray(0)) + o else bans[key(s, o)] = true
        }
    }

    private fun key(s: Int, t: Int) = (s.toLong() shl 32) or t.toLong()
    private fun oneWay(e: Int) = flags[e].toInt() and 1 != 0
    private fun link(e: Int) = flags[e].toInt() and 2 != 0
    private fun ring(e: Int) = flags[e].toInt() and 4 != 0
    private fun rank(e: Int) = flags[e].toInt() shr 3 and 7
    private fun head(s: Int) = if (s and 1 == 0) b[s shr 1] else a[s shr 1]
    private fun tail(s: Int) = if (s and 1 == 0) a[s shr 1] else b[s shr 1]
    private fun seconds(s: Int): Float { val e = s shr 1; return meters[e] / (kmh[e] / 3.6f) * (if (rank(e) == 7) 2f else 1f) + extra[e] }
    /** Los puntos del tramo en el sentido en que se recorre. */
    private fun point(s: Int, i: Int): Int { val e = s shr 1; return if (s and 1 == 0) ptAt[e] + i else ptAt[e + 1] - 1 - i }
    private fun count(s: Int) = ptAt[(s shr 1) + 1] - ptAt[s shr 1]
    private fun at(i: Int) = LatLng(pLat[i] / 1e5, pLng[i] / 1e5)

    /** Rumbo del tramo en sus primeros (o últimos) 20 m. */
    private fun heading(s: Int, end: Boolean): Double {
        val n = count(s); var i = if (end) n - 1 else 0; val o = point(s, i); var q = o; var d = 0.0
        while (d < 20) { i += if (end) -1 else 1; if (i !in 0 until n) break; val r = point(s, i); d += gap(pLat[q], pLng[q], pLat[r], pLng[r]); q = r }
        return if (end) bear(q, o) else bear(o, q)
    }
    private fun bear(i: Int, j: Int): Double { val k = cos(Math.toRadians(pLat[i] / 1e5)); return (Math.toDegrees(Math.atan2((pLng[j] - pLng[i]) * k, (pLat[j] - pLat[i]).toDouble())) + 360) % 360 }

    /** Un punto sobre un tramo: [t] de 0 a 1 en el sentido de [s]. */
    private class Spot(val s: Int, val t: Float, val off: Double, val lat: Int, val lng: Int, val seg: Int)

    private fun spots(p: LatLng, heading: Float?, leaving: Boolean): List<Spot> {
        val y = p.latitude * 1e5; val x = p.longitude * 1e5; val c = cos(Math.toRadians(p.latitude)); var reach = 0.004e5
        val near = ArrayList<Spot>()
        while (near.isEmpty() && reach < 0.05e5) {
            for (e in a.indices) {
                var best = Double.MAX_VALUE; var bi = 0; var bt = 0.0
                for (i in ptAt[e] until ptAt[e + 1] - 1) {
                    val y0 = pLat[i] - y; val y1 = pLat[i + 1] - y; if ((y0 > reach && y1 > reach) || (y0 < -reach && y1 < -reach)) continue
                    val x0 = pLng[i] - x; val x1 = pLng[i + 1] - x; if ((x0 > reach && x1 > reach) || (x0 < -reach && x1 < -reach)) continue
                    val dx = (x1 - x0) * c; val dy = y1 - y0; val l = dx * dx + dy * dy; val t = if (l == 0.0) 0.0 else (-(x0 * c * dx + y0 * dy) / l).coerceIn(0.0, 1.0)
                    val d = hypot(x0 * c + t * dx, y0 + t * dy); if (d < best) { best = d; bi = i; bt = t }
                }
                if (best > reach) continue
                var s = 0.0; for (i in ptAt[e] until bi) s += gap(pLat[i], pLng[i], pLat[i + 1], pLng[i + 1]); s += gap(pLat[bi], pLng[bi], pLat[bi + 1], pLng[bi + 1]) * bt
                val la = (pLat[bi] + (pLat[bi + 1] - pLat[bi]) * bt).toInt(); val lo = (pLng[bi] + (pLng[bi + 1] - pLng[bi]) * bt).toInt(); val f = (s / meters[e]).toFloat().coerceIn(0f, 1f); val m = best * M
                val dir = bear(bi, bi + 1)
                fun cost(h: Double) = m + if (heading == null) 0.0 else turn(heading.toDouble(), h).let { if (abs(it) > 110) 900.0 else if (abs(it) > 55) 30.0 else 0.0 }
                near += Spot(e * 2, f, cost(dir), la, lo, bi - ptAt[e]); if (!oneWay(e)) near += Spot(e * 2 + 1, 1 - f, cost(dir + 180), la, lo, ptAt[e + 1] - 2 - bi)
            }
            reach *= 2.5
        }
        val min = near.minOfOrNull { it.off } ?: return emptyList()
        // Varias opciones: la calle más cercana puede ser la del otro sentido
        return near.filter { it.off <= min + (if (leaving && heading != null) 130 else 35) }.sortedBy { it.off }.take(14)
    }

    /** La ruta más rápida, o null si alguno de los dos puntos queda lejos de la red. [heading]: para dónde vas andando. */
    fun route(from: LatLng, to: LatLng, heading: Float? = null): RouteInfo? {
        val starts = spots(from, heading, true); val goals = spots(to, null, false).groupBy { it.s }
        if (starts.isEmpty() || goals.isEmpty()) return null
        val n = a.size * 2; val g = FloatArray(n) { Float.MAX_VALUE }; val parent = IntArray(n) { -1 }; val heap = Heap()
        val ty = to.latitude * 1e5; val tx = to.longitude * 1e5; val c = cos(Math.toRadians(to.latitude))
        fun rest(s: Int): Float { val v = head(s); return (hypot((nLng[v] - tx) * c, nLat[v] - ty) * M / 26.0).toFloat() }
        val first = HashMap<Int, Spot>()
        var best = Float.MAX_VALUE; var end: Spot? = null
        for (s in starts) { val cost = (s.off * .7).toFloat() - s.t * seconds(s.s); if (cost < g[s.s]) { g[s.s] = cost; first[s.s] = s; heap.push(s.s, cost + seconds(s.s) + rest(s.s)) } }
        while (true) {
            val s = heap.pop(); if (s < 0) break
            if (heap.key >= best) break
            val full = g[s] + seconds(s); if (heap.key > full + rest(s) + .5f) continue      // ya había un camino mejor
            goals[s]?.forEach { e -> val f = first[s]; if (parent[s] >= 0 || f == null || f.t <= e.t) { val t = g[s] + seconds(s) * e.t + (e.off * .7).toFloat(); if (t < best) { best = t; end = e } } }
            val v = head(s); val forced = only[s]
            for (i in outAt[v] until outAt[v + 1]) {
                val o = outs[i]; if (forced != null && o !in forced) continue
                if (bans.containsKey(key(s, o))) continue
                val extra = if (o == (s xor 1)) { if (outAt[v + 1] - outAt[v] > 1) continue else 25f } else {
                    val t = turn(heading(s, true), heading(o, false)); val w = abs(t)
                    (if (ring(s shr 1) || ring(o shr 1) || w < 40) 0f else if (w > 150) 20f else if (t < 0) 6f else 3f) + (if (rank(o shr 1) < rank(s shr 1) - 1 && w > 40) 3f else 0f)
                }
                val cost = full + extra
                if (cost < g[o] - .01f) { g[o] = cost; parent[o] = s; first.remove(o); heap.push(o, cost + seconds(o) + rest(o)) }
            }
        }
        val goal = end ?: return null
        val path = ArrayList<Int>(); var s = goal.s; while (true) { path += s; val q = parent[s]; if (q < 0 || path.size > n) break; s = q }
        path.reverse(); val start = first[path[0]] ?: return null
        return build(path, start, goal, to, (best - start.off * .7 - goal.off * .7).toInt().coerceAtLeast(5))
    }

    private fun build(path: List<Int>, start: Spot, goal: Spot, to: LatLng, seconds: Int): RouteInfo {
        val pts = ArrayList<LatLng>(); val at = IntArray(path.size)         // at[i]: punto de la ruta donde empieza el tramo i
        fun add(p: LatLng) { if (pts.isEmpty() || pts.last() != p) pts += p }
        for ((i, s) in path.withIndex()) {
            val lo = if (i == 0) start.seg + 1 else 0; val hi = if (i == path.lastIndex) goal.seg else count(s) - 1
            if (i == 0) add(LatLng(start.lat / 1e5, start.lng / 1e5))
            at[i] = pts.size - if (i == 0 || pts.isEmpty()) 0 else 1
            for (k in lo..hi) add(at(point(s, k)))
        }
        add(LatLng(goal.lat / 1e5, goal.lng / 1e5)); if (pts.size < 2) pts += LatLng(to.latitude, to.longitude)
        var total = 0.0; for (i in 1 until pts.size) total += RouteGeometry.dist(pts[i - 1], pts[i])
        return RouteInfo(pts, seconds, total.toInt(), steps(path, pts, at, to), offline = true)
    }

    private class Turn(val at: Int, val kind: String, val text: String, val name: String, val angle: Double)

    /** Los giros, dichos como los dice Google: así la voz grabada también los sabe. */
    private fun steps(path: List<Int>, pts: List<LatLng>, at: IntArray, to: LatLng): List<Step> {
        fun along(i: Int, back: Boolean): Double {      // rumbo de la ruta 20 m antes o después del punto i
            var k = i; var d = 0.0; while (d < 20) { val q = if (back) k - 1 else k + 1; if (q !in pts.indices) break; d += RouteGeometry.dist(pts[k], pts[q]); k = q }
            return if (k == i) 0.0 else (if (back) RouteGeometry.bearing(pts[k], pts[i]) else RouteGeometry.bearing(pts[i], pts[k])).toDouble()
        }
        /** El nombre de la vía por donde sigue, aunque el primer pedacito no lo tenga. */
        fun road(i: Int): String { var d = 0f; for (k in i until path.size) { val e = path[k] shr 1; if (names[name[e]].isNotEmpty() && !ring(e)) return names[name[e]]; d += meters[e]; if (d > 60) break }; return "" }
        val out = ArrayList<Turn>(); var i = 1
        while (i < path.size) {
            val s = path[i - 1]; val t = path[i]; val v = head(s)
            if (ring(t shr 1) && !ring(s shr 1)) {
                var exits = 0; var k = i
                while (k < path.size && ring(path[k] shr 1)) {
                    val w = head(path[k])
                    for (q in outAt[w] until outAt[w + 1]) { val o = outs[q]; if (!ring(o shr 1) && rank(o shr 1) < 7 || k + 1 < path.size && o == path[k + 1] && !ring(o shr 1)) exits++ }
                    k++
                }
                val n = if (k < path.size) road(k) else ""
                out += Turn(at[i], "ROUNDABOUT_RIGHT", if (k < path.size && exits in 1..6) "En la rotonda, toma la ${ORDER[exits - 1]} salida" else "En la rotonda, continúa", n, 0.0)
                i = k + 1; continue
            }
            val w = turn(along(at[i], true), along(at[i], false)); val m = abs(w); val side = if (w > 0) "derecha" else "izquierda"; val right = w > 0
            // Por dónde más se podía seguir
            var rival = 999.0; var rivalRank = 9; var other = 0
            for (q in outAt[v] until outAt[v + 1]) { val o = outs[q]; if (o == t || o == (s xor 1)) continue; other++; val x = turn(heading(s, true), heading(o, false)); if (abs(x) < abs(rival)) { rival = x; rivalRank = rank(o shr 1) } }
            val same = name[s shr 1] != 0 && name[s shr 1] == name[t shr 1]
            if (s == (t xor 1)) out += Turn(at[i], "UTURN_LEFT", "Da la vuelta en U", road(i), 180.0)
            else if (other > 0) {
                val off = link(t shr 1) && !link(s shr 1)
                if (m < 32) {
                    val fork = abs(rival) < 50 && rivalRank <= rank(t shr 1) + 1 && rivalRank < 7 && abs(rival - w) > 8
                    if (off && abs(rival) < 50) out += Turn(at[i], if (w > rival) "RAMP_RIGHT" else "RAMP_LEFT", "Toma la salida a la " + if (w > rival) "derecha" else "izquierda", road(i), w)
                    else if (fork && !(same && m < abs(rival) + 5) && !(m < 12 && abs(rival) > 25 && rivalRank > rank(t shr 1))) out += Turn(at[i], if (w > rival) "FORK_RIGHT" else "FORK_LEFT", "Mantente a la " + if (w > rival) "derecha" else "izquierda", road(i), w)
                } else if (!(same && m < 55 && abs(rival) > m + 15)) {
                    if (m < 50) out += Turn(at[i], if (right) "TURN_SLIGHT_RIGHT" else "TURN_SLIGHT_LEFT", "Gira levemente a la $side", road(i), w)
                    else if (m > 135) out += Turn(at[i], if (right) "TURN_SHARP_RIGHT" else "TURN_SHARP_LEFT", "Gira cerrado a la $side", road(i), w)
                    else out += Turn(at[i], if (right) "TURN_RIGHT" else "TURN_LEFT", "Gira a la $side", road(i), w)
                }
            }
            i++
        }
        // Dos giros pegados para el mismo lado son una sola maniobra: la vuelta en U de una avenida, o el cruce del separador
        var k = 1
        while (k < out.size) {
            val p = out[k - 1]; val q = out[k]; var d = 0.0; for (x in p.at until q.at) d += RouteGeometry.dist(pts[x], pts[x + 1])
            if (d < 32 && p.angle * q.angle > 0 && p.kind != "UTURN_LEFT" && q.kind != "UTURN_LEFT") {
                val sum = p.angle + q.angle; val side = if (sum > 0) "derecha" else "izquierda"
                if (abs(sum) > 150) { out[k - 1] = Turn(p.at, if (sum > 0) "UTURN_RIGHT" else "UTURN_LEFT", "Da la vuelta en U", q.name, sum); out.removeAt(k); continue }
                if (d < 18 && abs(sum) in 50.0..135.0) { out[k - 1] = Turn(p.at, if (sum > 0) "TURN_RIGHT" else "TURN_LEFT", "Gira a la $side", q.name, sum); out.removeAt(k); continue }
            }
            k++
        }
        val steps = ArrayList<Step>()
        val n0 = road(0); steps += Step(if (n0.isEmpty()) "Continúa" else "Continúa por $n0", "DEPART", pts[0])
        out.forEach { steps += Step(if (it.name.isEmpty()) it.text else "${it.text} hacia ${it.name}", it.kind, pts[it.at]) }
        // De qué lado queda
        val l = pts.last(); val away = RouteGeometry.dist(l, to)
        if (away in 6.0..120.0) { val w = turn(along(pts.lastIndex, true), RouteGeometry.bearing(l, to).toDouble()); if (abs(w) in 25.0..155.0) steps[steps.lastIndex] = steps.last().let { it.copy(instruction = it.instruction + "\nEl destino está a la " + if (w > 0) "derecha" else "izquierda") } }
        return steps
    }

    /** La esquina de dos vías ("calle 50 con carrera 19") más cercana a [near]. */
    fun corner(one: String, two: String, near: LatLng): LatLng? {
        fun ids(q: String): Set<Int> { val k = plain(q); return names.indices.filterTo(HashSet()) { it > 0 && plain(names[it]) == k } }
        val i = ids(one); val j = ids(two); if (i.isEmpty() || j.isEmpty()) return null
        val first = HashSet<Int>(); for (e in a.indices) if (name[e] in i) { first += a[e]; first += b[e] }
        var best: LatLng? = null; var d = Double.MAX_VALUE
        for (e in a.indices) if (name[e] in j) for (v in intArrayOf(a[e], b[e])) if (v in first) { val p = LatLng(nLat[v] / 1e5, nLng[v] / 1e5); val x = RouteGeometry.dist(p, near); if (x < d) { d = x; best = p } }
        return best
    }

    private class Heap {
        private var k = FloatArray(1024); private var v = IntArray(1024); private var n = 0; var key = 0f
        fun push(x: Int, f: Float) {
            if (n == k.size) { k = k.copyOf(n * 2); v = v.copyOf(n * 2) }
            var i = n++; while (i > 0) { val p = (i - 1) / 2; if (k[p] <= f) break; k[i] = k[p]; v[i] = v[p]; i = p }; k[i] = f; v[i] = x
        }
        fun pop(): Int {
            if (n == 0) return -1
            val r = v[0]; key = k[0]; val f = k[--n]; val x = v[n]; var i = 0
            while (true) { var c = i * 2 + 1; if (c >= n) break; if (c + 1 < n && k[c + 1] < k[c]) c++; if (k[c] >= f) break; k[i] = k[c]; v[i] = v[c]; i = c }
            k[i] = f; v[i] = x; return r
        }
    }

    companion object {
        private const val M = 1.1054          // metros por cada 0,00001 grados
        private val ORDER = listOf("primera", "segunda", "tercera", "cuarta", "quinta", "sexta")
        private fun gap(y0: Int, x0: Int, y1: Int, x1: Int) = hypot((y1 - y0).toDouble(), (x1 - x0) * cos(Math.toRadians(y0 / 1e5))) * M
        private fun turn(from: Double, to: Double) = ((to - from) % 360 + 540) % 360 - 180
        /** Minúsculas, sin tildes y con un solo espacio. Letra por letra: con expresiones, 17.000 nombres tardaban 9 segundos. */
        fun plain(s: String): String {
            val o = StringBuilder(s.length)
            for (ch in s) {
                val c = when (val l = ch.lowercaseChar()) { 'á', 'à', 'ä', 'â' -> 'a'; 'é', 'è', 'ë', 'ê' -> 'e'; 'í', 'ì', 'ï' -> 'i'; 'ó', 'ò', 'ö', 'ô' -> 'o'; 'ú', 'ù', 'ü' -> 'u'; 'ñ' -> 'n'; else -> l }
                if (c == '\u0301' || c == '\u0303' || c == '\u0308') continue
                if (c in 'a'..'z' || c in '0'..'9') o.append(c) else if (o.isNotEmpty() && o.last() != ' ') o.append(' ')
            }
            if (o.isNotEmpty() && o.last() == ' ') o.setLength(o.length - 1)
            return o.toString()
        }

        @Volatile private var ready: java.lang.ref.SoftReference<OfflineRoads>? = null
        /** Se carga solo cuando hace falta, y si la memoria aprieta Android la puede soltar. No llamar en el hilo principal. */
        @Synchronized fun get(c: Context): OfflineRoads? = ready?.get() ?: runCatching { c.assets.open("vias.red").use { OfflineRoads(it) } }
            .onFailure { android.util.Log.e("JOYVIAS", "no abrió", it) }.getOrNull()?.also { ready = java.lang.ref.SoftReference(it) }
    }
}
