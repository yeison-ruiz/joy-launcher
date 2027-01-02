package com.yeison.joylauncher.data

import kotlin.math.abs
import kotlin.math.cos

/** Dónde se dibuja el carro en este instante. */
data class CarPose(val lat: Double, val lng: Double, val heading: Double)

/** Desde dónde se mira el mapa. [left], [top] y [bottom]: orillas tapadas, en píxeles. */
data class Cam(val lat: Double, val lng: Double, val zoom: Double, val tilt: Double, val bearing: Double, val left: Double, val top: Double, val bottom: Double) {
    /** ¿Se nota la diferencia? Si no, no vale la pena volver a dibujar el mapa. */
    fun near(o: Cam) = abs(lat - o.lat) < 2e-7 && abs(lng - o.lng) < 2e-7 && abs(zoom - o.zoom) < 0.002 && abs(tilt - o.tilt) < 0.05 &&
        abs(Angle.diff(bearing, o.bearing)) < 0.05 && abs(left - o.left) < 0.5 && abs(top - o.top) < 0.5 && abs(bottom - o.bottom) < 0.5

    /** ¿El mapa quedó mirando otra cosa? (alguien más movió la cámara: hay que volver a donde vas) */
    fun lost(realLat: Double, realLng: Double, realZoom: Double): Boolean {
        val dy = (realLat - lat) * 110_540.0; val dx = (realLng - lng) * 111_320.0 * cos(Math.toRadians(lat))
        return abs(realZoom - zoom) > 0.3 || dx * dx + dy * dy > 60.0 * 60.0
    }

    fun toward(o: Cam, k: Double): Cam {
        fun m(a: Double, b: Double) = a + (b - a) * k
        return Cam(m(lat, o.lat), m(lng, o.lng), m(zoom, o.zoom), m(tilt, o.tilt), Angle.mix(bearing, o.bearing, k), m(left, o.left), m(top, o.top), m(bottom, o.bottom))
    }
}

/** Una línea por la que se anda: la de la ruta. */
interface Rail {
    /** El carro a [m] metros del inicio. */
    fun at(m: Double): CarPose
    /** A cuántos metros queda [p], buscando cerca de [around]. null: está lejos de la línea. */
    fun find(p: CarPose, around: Double): Double?
}

object Angle {
    /** Cuánto hay que girar de [a] a [b], por el lado más corto (-180..180). */
    fun diff(a: Double, b: Double): Double { val d = ((b - a) % 360 + 540) % 360 - 180; return if (d == -180.0) 180.0 else d }
    fun mix(a: Double, b: Double, k: Double) = ((a + diff(a, b) * k) % 360 + 360) % 360
}

/**
 * Lleva el carro de una lectura del GPS a la siguiente a velocidad pareja, y la cámara con él.
 * El mapa y el carro salen de la misma cuenta y en el mismo instante: por eso el carro no tiembla sobre la vía.
 */
class MapMotion {
    private var from = CarPose(0.0, 0.0, 0.0)
    private var to: CarPose? = null
    private var start = 0L
    private var moveMs = 1L
    private var turnMs = 1L
    private var viewFrom = 0.0
    private var zoomFrom = 0.0
    private var zoomTo = 0.0

    val ready get() = to != null

    // Con ruta el carro no va en línea recta de una lectura a la otra (eso cortaba las esquinas por encima de las casas):
    // avanza en metros por la línea, y en cada cuadro se dibuja en el punto de la línea que le toca
    private var rail: Rail? = null
    private var mFrom = 0.0
    private var mTo = 0.0
    private var held = 0
    private var gap = CarPose(0.0, 0.0, 0.0)     // lo que le faltaba para estar en la línea: se borra en un momentico
    private var shown: CarPose? = null           // lo último que se dibujó en la línea, y en qué metro
    private var shownM = 0.0

    /** Nueva posición en la ruta: hay que ir en el metro [meters] de [r] dentro de [ms]. */
    fun follow(now: Long, r: Rail, meters: Double, zoom: Double, ms: Long) {
        val same = rail === r
        val was = if (to == null) null else if (same) shown else car(now)
        val here = if (rail === r) mFrom + (mTo - mFrom) * k(now, moveMs) else was?.let { r.find(it, meters) }
        var goal = meters
        val snap = here == null || abs(goal - here) > JUMP
        // Si el cálculo se pasó un poquito, espera en vez de echar reversa
        if (!snap && rail === r && goal < here!! - 0.5 && here - goal < 25 && held < 4) { held++; goal = here } else held = 0
        val start0 = if (snap) goal else here!!
        val on = r.at(if (same && !snap) shownM else start0)      // si la línea se afinó, el carro se acomoda suave
        val g = if (snap || was == null) null else CarPose(was.lat - on.lat, was.lng - on.lng, Angle.diff(on.heading, was.heading))
        val view = if (snap) on.heading else viewBearing(now); val z = if (to == null) zoom else zoom(now)
        gap = if (g == null || far(CarPose(on.lat, on.lng, 0.0), was!!, 40.0)) CarPose(0.0, 0.0, 0.0) else g
        way = null; rail = r; mFrom = start0; mTo = goal; viewFrom = view; zoomFrom = z; zoomTo = zoom
        to = r.at(goal); start = now; moveMs = ms.coerceAtLeast(1); turnMs = minOf(moveMs, TURN)
    }

    // Sin ruta también va por la calle: [way] es el camino hasta la posición nueva, volteando en las esquinas
    private var way: WayRail? = null

    /**
     * Nueva posición: hay que estar allá en [ms], andando por [path]. [street]: es una posición sobre una calle; si no hay camino por
     * las calles y queda lejos, se pasa de una en vez de atravesar las casas.
     */
    fun go(now: Long, target: CarPose, zoom: Double, ms: Long, path: List<com.google.android.gms.maps.model.LatLng>? = null, street: Boolean = false) {
        val t = to
        // La primera vez, un salto grande, o al soltarse de la ruta para coger otra calle: de una, sin atravesar las casas
        if (t == null || far(car(now), target, if (street && path == null) HOP else if (rail != null && path == null) 40.0 else JUMP)) {
            rail = null; way = null
            from = target; to = target; start = now; moveMs = 1; turnMs = 1; viewFrom = target.heading; zoomFrom = zoom; zoomTo = zoom
            return
        }
        val view = viewBearing(now); val z = zoom(now)
        from = car(now); rail = null; way = path?.takeIf { it.size >= 2 }?.let(::WayRail)?.takeIf { it.length > 1 }; viewFrom = view; zoomFrom = z
        to = target; zoomTo = zoom; start = now; moveMs = ms.coerceAtLeast(1); turnMs = minOf(moveMs, TURN)
    }

    private fun far(a: CarPose, b: CarPose, max: Double): Boolean {
        val dy = (b.lat - a.lat) * 110_540.0; val dx = (b.lng - a.lng) * 111_320.0 * cos(Math.toRadians(a.lat))
        return dx * dx + dy * dy > max * max
    }
    private fun k(now: Long, ms: Long) = ((now - start).toDouble() / ms).coerceIn(0.0, 1.0)
    fun moving(now: Long) = to != null && now - start < moveMs

    fun car(now: Long): CarPose {
        val t = to ?: return from; val k = k(now, moveMs)
        rail?.let { r ->
            val m = mFrom + (mTo - mFrom) * k; val p = r.at(m); val f = 1 - k(now, turnMs)
            return CarPose(p.lat + gap.lat * f, p.lng + gap.lng * f, Angle.mix(p.heading, p.heading + gap.heading, f)).also { shown = it; shownM = m }
        }
        shown = null
        way?.let { w ->
            val (p, h) = w.at(w.length * k); val f = 1 - k(now, turnMs)
            // Si se había pasado de la esquina se acomoda de para atrás, pero el carro no da la vuelta: gira derecho a su rumbo nuevo
            val back = h == null || w.length < 60 && (abs(Angle.diff(h, from.heading)) > 110 || abs(Angle.diff(h, t.heading)) > 110)
            if (back) return CarPose(p.latitude, p.longitude, Angle.mix(from.heading, t.heading, k(now, turnMs)))
            val dir = h!!
            return CarPose(p.latitude, p.longitude, Angle.mix(dir, from.heading, f * f))
        }
        return CarPose(from.lat + (t.lat - from.lat) * k, from.lng + (t.lng - from.lng) * k, Angle.mix(from.heading, t.heading, k(now, turnMs)))
    }
    /** Hacia dónde mira la cámara: gira más despacio que el carro, así en las curvas se ve al carro voltear. */
    fun viewBearing(now: Long): Double = Angle.mix(viewFrom, to?.heading ?: 0.0, k(now, moveMs))
    fun zoom(now: Long): Double = zoomFrom + (zoomTo - zoomFrom) * k(now, moveMs)

    companion object {
        private const val TURN = 700L
        private const val JUMP = 400.0
        private const val HOP = 22.0
    }
}

/** Cuando el mapa vuelve a seguirte (o cambias de 2D a 3D), la cámara llega suave en vez de saltar. */
class CamCatch(private val from: Cam, private val at: Long, private val ms: Long = 650L) {
    fun done(now: Long) = now - at >= ms
    fun mix(goal: Cam, now: Long): Cam {
        val t = ((now - at).toDouble() / ms).coerceIn(0.0, 1.0)
        return from.toward(goal, t * t * (3 - 2 * t))
    }
}

/** El carro son 36 fotos de su modelo 3D, una cada 10 grados: se ve igual y no le cuesta nada a la pantalla. */
object CarFrames {
    const val STEP = 10
    /** Foto que va para un carro que apunta a [heading] con el mapa girado a [bearing], y lo que falta girarla. */
    fun pick(heading: Double, bearing: Double): Pair<String, Float> {
        val rel = Angle.mix(0.0, heading - bearing, 1.0)
        val i = Math.round(rel / STEP).toInt() % (360 / STEP)
        return "%03d".format(java.util.Locale.US, i * STEP) to Angle.diff(i * STEP.toDouble(), rel).toFloat()
    }
}

/**
 * Cuida que el mapa ande fluido: si manejando dibuja muy pocos cuadros por segundo, va quitando lo menos importante
 * (primero los negocios pequeños y las flechas, después los demás negocios). Si ni así alcanza, inclina un poco menos el mapa.
 * Calles, barrios y ruta nunca se quitan.
 */
class MapLoad {
    var level = 0
        private set
    private var skip = WARM_UP
    private var seconds = 0
    private var frames = 0
    val hidden: List<String> get() = when (level) { 0 -> emptyList(); 1 -> listOf("negocios-mas", "sentido"); else -> listOf("negocios-mas", "sentido", "negocios", "via-sombra") }

    /** Inclinado se ve media ciudad, y dibujarla es lo que más pesa. */
    fun tilt(wanted: Double) = if (level >= 3) minOf(wanted, 54.0) else wanted

    /** Un segundo más. @return true si hay que quitar algo. */
    fun second(drawn: Int, moving: Boolean): Boolean {
        if (level >= 3 || !moving) return false      // quieto el mapa casi no dibuja: no dice nada
        if (skip > 0) { skip--; return false }
        seconds++; frames += drawn
        if (seconds < WINDOW) return false
        val slow = frames < SLOW * seconds
        seconds = 0; frames = 0
        if (slow) { level++; skip = WARM_UP }
        return slow
    }
    companion object { const val WARM_UP = 10; const val WINDOW = 15; const val SLOW = 11 }
}
