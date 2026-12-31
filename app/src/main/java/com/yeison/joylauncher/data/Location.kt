package com.yeison.joylauncher.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Ubicación del carro. Principal: el servicio de Google (como Google Maps). Respaldo: el GPS directo de Android,
 * si no hay servicio de Google o si se queda callado.
 */
class LocationHub(context: Context, private val google: LocationSource = PlayLocation(context.applicationContext)) {
    private val appContext = context.applicationContext
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _location = MutableStateFlow<Location?>(null)
    val location: StateFlow<Location?> = _location

    /** Velocidad en km/h */
    private val _speedKmh = MutableStateFlow(0)
    val speedKmh: StateFlow<Int> = _speedKmh

    private var running = false

    // ---- Diagnóstico (se muestra en Ajustes) ----
    private val _status = MutableStateFlow("Sin datos del GPS todavía")
    val status: StateFlow<String> = _status
    @Volatile var preciseDenied = false
        private set

    private var lastAcceptAt = 0L

    // ---- Huecos del GPS ----
    // Si el GPS se pone impreciso o se calla mientras vas andando, la flecha sigue con la velocidad y el rumbo
    // que traías (como Waze en un túnel). Antes se botaban esas lecturas y quedaba congelada hasta 10 s.
    private var real: Location? = null     // última posición buena de verdad
    private var estimating = false         // lo que se ve ahora es calculado
    private var estAt = 0L
    private var velN = 0.0                 // velocidad calculada, m/s al norte y al oriente
    private var velE = 0.0
    private var hintAt = 0L
    private var directAt = 0L

    /** @param hint lectura imprecisa: no manda, pero corrige de a poco. */
    private fun estimate(now: Long, hint: Location?, pace: Float? = null) {
        val base = _location.value ?: return
        val dt = ((now - maxOf(lastAcceptAt, estAt)) / 1000.0).coerceIn(0.0, 5.0)
        if (dt < 0.5) return
        if (!estimating) {
            val v0 = if (_speedKmh.value > 0) base.speed.toDouble() else 0.0
            if (v0 > 0 && !base.hasBearing()) return
            val h = Math.toRadians(base.bearing.toDouble()); velN = v0 * Math.cos(h); velE = v0 * Math.sin(h)
        }
        val kx = 111_320.0 * Math.cos(Math.toRadians(base.latitude))
        var n = velN * dt; var e = velE * dt
        var hold = false
        if (hint != null) {
            hintAt = now
            // Diferencia entre lo calculado y lo que dice la lectura: corrige un poco la posición y un poco la velocidad
            val rn = (hint.latitude - base.latitude) * 110_540.0 - n
            val re = (hint.longitude - base.longitude) * kx - e
            velN += 0.09 * rn / dt; velE += 0.09 * re / dt
            n += 0.35 * rn; e += 0.35 * re
            val said = if (hint.hasSpeed() && hint.speed > 0f && hint.speed <= 55f) hint.speed.toDouble() else 0.0
            val mag = Math.hypot(velN, velE)
            if (said > 0) {
                if (hint.hasBearing()) { val h = Math.toRadians(hint.bearing.toDouble()); velN = said * Math.cos(h); velE = said * Math.sin(h) }
                else if (mag > 0.5) { velN *= said / mag; velE *= said / mag }
            }
            hold = Math.hypot(velN, velE) < 1.5 && Math.hypot(rn, re) < 20   // casi quieto: no baila
        } else if (pace != null) {      // el GPS está volviendo: su velocidad sí sirve, su posición todavía no
            hintAt = now
            val mag = Math.hypot(velN, velE)
            if (mag > 0.5) { velN *= pace / mag; velE *= pace / mag }
        } else if (now - lastGpsAt > 6_000) { val k = Math.pow(0.92, dt); velN *= k; velE *= k }   // mucho rato a ciegas: va soltando
        if (hold) { n = 0.0; e = 0.0 }
        val mag = Math.hypot(velN, velE)
        val v = if (hold || mag < 0.8) 0.0 else mag
        val dir = if (v > 1.5) ((Math.toDegrees(Math.atan2(velE, velN)) + 360) % 360).toFloat() else base.bearing
        estimating = true; estAt = now
        _speedKmh.value = (v * 3.6).toInt()
        _location.value = Location(if (hint == null) BLIND else GUESSED).apply {
            latitude = base.latitude + n / 110_540.0; longitude = base.longitude + e / kx
            // Siempre "imprecisa": así nadie decide con ella que te saliste de la ruta
            accuracy = maxOf(36f, hint?.accuracy ?: (40f + (now - lastGpsAt) / 1000f))
            speed = v.toFloat(); bearing = dir
            time = System.currentTimeMillis(); elapsedRealtimeNanos = now * 1_000_000L
        }
    }

    private val coaster = object : Runnable {
        override fun run() {
            if (!running) return
            val now = android.os.SystemClock.elapsedRealtime()
            if (real != null && lastGpsAt > 0L && _speedKmh.value > 0 && now - maxOf(lastGpsAt, hintAt) > 2200) {
                if (now - lastGpsAt < 15_000) { if (_speedKmh.value > 7) estimate(now, null) }
                else {
                    // Más de 15 s a ciegas: no se inventa más, espera quieta
                    _speedKmh.value = 0
                    _location.value?.let { l -> _location.value = Location(l).apply { speed = 0f; elapsedRealtimeNanos = now * 1_000_000L } }
                }
            }
            ticker.postDelayed(this, 1000)
        }
    }
    private var outliers = 0
    private val hist = ArrayDeque<Location>()
    @Volatile private var lastGpsAt = 0L
    private var lastFineAt = 0L
    private var wasMoving = false
    private var lastRawDist = 0f
    private var departStreak = 0
    // Velocidad del chip GPS (NMEA). Solo se confía en ella si alguna vez marcó que ibas andando:
    // hay chips que la mandan siempre en 0 y ahí seguimos con la calculada.
    @Volatile private var chipSpeed = -1f
    @Volatile private var chipAt = 0L
    private var chipStuck = 0
    @Volatile var chipTrusted = false
        private set

    /** Una frase NMEA del chip GPS (también la usan las pruebas). */
    internal fun onNmea(sentence: String, nowElapsed: Long = android.os.SystemClock.elapsedRealtime()) {
        nmeaRawAt = nowElapsed
        val v = Nmea.speedMs(sentence) ?: return
        chipSpeed = v; chipAt = nowElapsed
        if (v > 2f) chipTrusted = true
        onNmeaPosition(sentence, v, nowElapsed)
    }

    // ---- Respaldo: posición directa del chip ----
    // Si Android deja de entregar ubicaciones, o entrega siempre la misma mientras el chip dice que avanzas,
    // la flecha sigue con la posición que manda el chip.
    private var cbAt = 0L            // última ubicación entregada por Android
    private var cbMovedAt = 0L       // última vez que esa ubicación cambió
    private var cbLat = 0.0
    private var cbLng = 0.0
    private var cbAcc = 8f
    private var nmeaAt = 0L
    private var startedAt = 0L
    private var actedAt = -1_000_000L
    private var restarts = 0
    private var satSeen = 0
    private var satStrong = 0
    private var satAt = 0L

    /** Aviso para mostrar sobre el mapa cuando no hay GPS (null = todo bien). */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice

    private fun noFixMs(now: Long) = now - maxOf(lastGpsAt, startedAt)
    private fun health(now: Long): GpsHealth.State =
        GpsHealth.state(noFixMs(now), now - maxOf(nmeaRawAt, satAt, cbAt, startedAt), if (now - satAt < 10_000) satStrong else 0)

    internal fun onSatellites(seen: Int, strong: Int, now: Long = android.os.SystemClock.elapsedRealtime()) {
        satSeen = seen; satStrong = strong; satAt = now
    }
    private val gnss = object : android.location.GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(st: android.location.GnssStatus) {
            var strong = 0
            for (i in 0 until st.satelliteCount) if (st.getCn0DbHz(i) >= GpsHealth.GOOD_SIGNAL) strong++
            onSatellites(st.satelliteCount, strong)
        }
    }

    private fun callbackFrozen(now: Long, lat: Double, lng: Double): Boolean =
        cbAt > 0L && now - cbMovedAt > 3000 && metersBetween(cbLat, cbLng, lat, lng) > 30f

    private fun onNmeaPosition(sentence: String, speed: Float, now: Long) {
        val (lat, lng) = Nmea.position(sentence) ?: return
        TripLog.add("n", lat, lng, speed)
        nmeaAt = now
        val silent = now - maxOf(cbAt, startedAt) > 2500
        if (!silent && !callbackFrozen(now, lat, lng)) return
        usingChip = true
        process(Location(LocationManager.GPS_PROVIDER).apply {
            latitude = lat; longitude = lng; accuracy = cbAcc.coerceIn(3f, 15f); this.speed = speed
            time = System.currentTimeMillis(); elapsedRealtimeNanos = now * 1_000_000L
        }, now)
    }
    @Volatile private var usingChip = false

    private fun metersBetween(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Float {
        val out = FloatArray(1); Location.distanceBetween(aLat, aLng, bLat, bLng, out); return out[0]
    }

    // Hora de cada lectura. Algunas pantallas la mandan en 0 o repetida: ahí se usa la hora en que llegó.
    private var lastStamp = 0L
    private fun stamp(loc: Location, now: Long): Long {
        val e = loc.elapsedRealtimeNanos / 1_000_000L
        val t = if (e > lastStamp && now - e in -1000L..10_000L) e else maxOf(now, lastStamp)
        lastStamp = t
        return t
    }

    /** Lo que se movió el GPS en los últimos 30 s, sin filtros: dice de una si la pantalla está mandando datos vivos. */
    private val trail = ArrayDeque<Triple<Long, Double, Double>>()
    private var summary = ""
    private fun publishStatus(now: Long) {
        val state = health(now)
        _notice.value = GpsHealth.notice(state, noFixMs(now))
        val sats = GpsHealth.text(state, satSeen, satStrong) + if (restarts > 0) " · reinicios: $restarts" else ""
        if (summary.isEmpty()) {
            if (state != GpsHealth.State.OK && !preciseDenied) _status.value = "⚠ El GPS aún no da posición (${noFixMs(now) / 1000} s)\nSeñal: $sats\nServicio de Google: ${google.info}"
            return
        }
        while (trail.isNotEmpty() && now - trail.first().first > 30_000) trail.removeFirst()
        val far = trail.lastOrNull()?.let { b -> trail.maxOf { metersBetween(it.second, it.third, b.second, b.third) } } ?: 0f
        val age = (now - lastGpsAt) / 1000
        _status.value = (if (lastGpsAt > 0L && age >= 5) "⚠ El GPS no manda datos hace $age s\n" else "") + summary +
            "\nÚltima lectura: hace ${if (lastGpsAt > 0L) "$age s" else "?"} · en 30 s se movió ${far.toInt()} m · chip: " +
            (if (chipSpeed >= 0f && now - chipAt < 5000) "${(chipSpeed * 3.6f).toInt()} km/h" else "sin datos") +
            (if (usingChip) " · posición directa del chip" else "") + (if (directOn) "\nSeñal: $sats" else "") + "\nServicio de Google: ${google.info}"
    }

    private val ticker = android.os.Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = android.os.SystemClock.elapsedRealtime()
            val noFix = noFixMs(now)
            if (googleOn) {
                // Con el servicio de Google no se toca el chip, igual que Google Maps. Si no responde en 25 s
                // entra además el GPS directo; y cada minuto se le vuelve a pedir a Google.
                // Las lecturas de WiFi no cuentan: si los satélites llevan rato callados y vas andando, se busca de una vez.
                val noSat = now - maxOf(back.liveAt, startedAt)
                if (noSat > 10_000 && (_speedKmh.value > 5 || noFix > 10_000)) helpChip(now)
                if (!directOn && (noFix > 25_000 || (noSat > 10_000 && _speedKmh.value > 5))) startDirect(!preciseDenied)
                // Google ya responde parejo: se suelta el respaldo, que solo gasta procesador
                if (directOn && noFix < 3_000 && noSat < 3_000 && googleFineAt > 0L) { if (++googleSteady >= 5) stopDirect() } else googleSteady = 0
                if (noFix > 60_000 && now - actedAt > 60_000) { actedAt = now; askGoogle() }
            } else when (GpsHealth.action(health(now), noFix, now - actedAt)) {
                GpsHealth.Action.RESTART -> {
                    actedAt = now; restarts++
                    // Se apaga, se deja descansar 1,5 s y se prende: de inmediato el chip ni se entera
                    stop()
                    running = true
                    ticker.postDelayed({ if (running) { running = false; start() } }, 1500)
                    publishStatus(now)
                    return
                }
                GpsHealth.Action.NONE -> {}
            }
            if (TripLog.on) TripLog.add("Z", if (directOn) 1 else 0, satSeen, satStrong, (now - back.liveAt) / 1000)   // cómo va la señal
            publishStatus(now)
            ticker.postDelayed(this, 3000)
        }
    }
    @Volatile private var nmeaRawAt = 0L
    private fun chipFresh(now: Long) = chipTrusted && chipSpeed >= 0f && now - chipAt < 2500
    private val nmeaListener = android.location.OnNmeaMessageListener { msg, _ -> onNmea(msg) }
    private var anchorOn = false
    private var anchorLat = 0.0
    private var anchorLng = 0.0

    private fun ageSec(l: Location) = (android.os.SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000_000L

    // internal: las pruebas unitarias le meten lecturas de GPS simuladas
    internal val listener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            val now = android.os.SystemClock.elapsedRealtime()
            TripLog.fix("g", loc)
            // Mientras Google esté mandando, el directo no se mezcla (dos fuentes intercaladas hacen temblar la flecha)
            if (googleFineAt > 0L && now - googleFineAt < 4000) return
            if (loc.provider == LocationManager.GPS_PROVIDER) directAt = now
            received(loc, now)
        }
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private var googleFineAt = 0L
    private val back = GpsReturn()
    private var helpedAt = 0L

    /** Le pasa al chip la hora y dónde están los satélites (por internet), para que se ubique más rápido. No lo reinicia. */
    private fun helpChip(now: Long) {
        if (preciseDenied || (helpedAt != 0L && now - helpedAt < 120_000)) return
        helpedAt = now
        for (cmd in listOf("force_time_injection", "force_psds_injection", "force_xtra_injection"))
            runCatching { lm.sendExtraCommand(LocationManager.GPS_PROVIDER, cmd, Bundle()) }
        TripLog.add("A")
    }

    /** ¿Está llegando GPS bueno ahora mismo? (aunque estés parqueado y la flecha no se mueva) */
    fun hasLiveFix(): Boolean = _location.value != null && lastGpsAt > 0L &&
        android.os.SystemClock.elapsedRealtime() - lastGpsAt < 6000 && cbAcc <= 40f
    private var directOn = false

    /** Ubicación del servicio de Google. Precisa = vale como GPS; imprecisa (WiFi o antenas) = como red. */
    private fun onGoogle(loc: Location) {
        TripLog.fix("f", loc)
        val now = android.os.SystemClock.elapsedRealtime()
        val fine = loc.hasAccuracy() && loc.accuracy <= 35f
        val l = Location(loc).apply { provider = if (fine) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER }
        if (fine) googleFineAt = now
        else if (loc.hasAccuracy() && loc.accuracy <= 100f && real != null && lastGpsAt > 0L && now - lastGpsAt < 60_000 &&
            (estimating || _speedKmh.value > 0 || (loc.hasSpeed() && loc.speed > 2.5f))) {
            // Impreciso pero andando: corrige de a poco (si el GPS directo está dando bueno, manda ese)
            if (directAt == 0L || now - directAt > 2500) estimate(now, loc)
            return
        }
        received(l, now)
    }

    private fun received(loc: Location, now: Long) {
            if (loc.provider == LocationManager.GPS_PROVIDER) {
                val e = loc.elapsedRealtimeNanos / 1_000_000L
                val sane = back.feed(if (now - e in 0L..5_000L) e else now, loc.latitude, loc.longitude, if (loc.hasSpeed()) loc.speed else null)
                // Volviendo y todavía sin cuadrar: se sigue por donde ibas, a la velocidad que dice el GPS
                if (!sane && real != null && now - maxOf(lastAcceptAt, estAt) < 15_000) { estimate(now, null, loc.speed); return }
            }
            if (loc.provider == LocationManager.GPS_PROVIDER) {
                if (cbAt == 0L || metersBetween(cbLat, cbLng, loc.latitude, loc.longitude) > 1f) {
                    cbMovedAt = now; usingChip = false
                    cbLat = loc.latitude; cbLng = loc.longitude
                }
                cbAt = now
                if (loc.hasAccuracy()) cbAcc = loc.accuracy
                if (usingChip) return   // Android repite la misma: manda la del chip
            }
            process(loc, now)
    }

    private fun process(loc: Location, now: Long) {
            // Preferimos el GPS puro: las otras fuentes solo si el GPS lleva 10 s sin MANDAR nada.
            // (Antes se miraba hace cuánto se movió la flecha: parqueado no se mueve, y a los 10 s
            //  dejaba entrar la ubicación por WiFi, que la hacía brincar.)
            if (loc.provider == LocationManager.GPS_PROVIDER) lastGpsAt = now
            else if (lastGpsAt > 0L && now - lastGpsAt < 10_000) return
            if (loc.provider != LocationManager.NETWORK_PROVIDER) lastFineAt = now
            else if (lastFineAt > 0L && now - lastFineAt < 10_000) return
            // Desde aquí la hora de la lectura es confiable
            loc.elapsedRealtimeNanos = stamp(loc, now) * 1_000_000L
            trail.addLast(Triple(now, loc.latitude, loc.longitude))
            // Velocidad: la del GPS, o calculada nosotros si la pantalla no la reporta
            val accNow = if (loc.hasAccuracy()) loc.accuracy else 50f
            // Velocidad calculada con el recorrido de los últimos 2–8 s del mismo GPS.
            // (La pantalla del carro casi nunca reporta velocidad, o la reporta siempre en 0: por eso
            //  la app creía que estabas quieto y la flecha se quedaba atrás.)
            // Solo cuenta si el recorrido de los últimos ~3–4 s va DERECHO hacia un lado: el "baile" del
            // GPS quieto va y viene (camino largo, avance corto) y antes se confundía con ir a 5 km/h.
            val computed = run {
                val age = { x: Location -> (loc.elapsedRealtimeNanos - x.elapsedRealtimeNanos) / 1e9f }
                // Normal: una lectura por segundo. Si la pantalla manda una cada varios segundos, se usa la más reciente.
                val win = hist.filter { it.provider == loc.provider && age(it) in 0.5f..12f }
                val old = win.firstOrNull { age(it) in 2.5f..4.5f } ?: win.lastOrNull { age(it) >= 2.5f }
                if (old != null && accNow <= 60f) {
                    val seq = win.dropWhile { it !== old } + loc
                    var path = 0f
                    for (i in 1 until seq.size) path += seq[i - 1].distanceTo(seq[i])
                    val net = old.distanceTo(loc)
                    // Para arrancar se exige un avance claro; ya andando basta con seguir avanzando (trancón).
                    // (Antes el mínimo crecía con la "precisión": con 20 m pedía 40 m, y a menos de 35 km/h te creía quieto.)
                    val going = path > 0f && if (wasMoving) net > 6f && net / path > 0.7f
                                             else net > (accNow * 2f).coerceIn(12f, 16f) && net / path > 0.75f
                    if (going) net / age(old) else 0f
                } else 0f
            }
            val reported = if (loc.hasSpeed()) loc.speed else 0f
            // Con la velocidad del chip (la de verdad) no hace falta adivinar: manda ella
            // Seguro: si el chip se queda pegado en 0 pero el carro claramente avanza, se deja de creerle
            // (6 lecturas: más que lo que tarda en bajar la calculada al frenar en un semáforo)
            if (chipFresh(now) && chipSpeed < 0.8f && computed > 3f) chipStuck++ else chipStuck = 0
            if (chipStuck >= 6) { chipTrusted = false; chipStuck = 0 }
            val chip = chipFresh(now)
            val speedMs = (if (chip) chipSpeed else maxOf(reported, computed)).let { if (it > 55f) 0f else it }
            wasMoving = speedMs >= 1f
            hist.addLast(Location(loc)); while (hist.size > 12) hist.removeFirst()   // más de 200 km/h en el carro: dato malo, se ignora
            summary = "Fuente: ${if (googleFineAt > 0L && now - googleFineAt < 4000) "Google" else if (loc.provider == LocationManager.GPS_PROVIDER) "GPS directo" else "red"} · precisión: ${if (loc.hasAccuracy()) loc.accuracy.toInt().toString() + " m" else "?"} · " +
                "velocidad: ${(speedMs * 3.6f).toInt()} km/h" +
                (if (chip) " (del chip GPS ✔)" else if (reported >= computed && reported > 0.5f) " (del GPS)" else " (calculada)") +
                if (preciseDenied) " · ⚠ ubicación APROXIMADA" else ""
            publishStatus(now)

            val shown = if (estimating) real else _location.value
            // Posición guardada en pantalla: la primera lectura buena manda sin filtros. Una por WiFi que
            // coincide con ella no aporta nada y se deja la guardada.
            if (seeded && shown != null && accNow > 50f && shown.distanceTo(loc) < accNow * 2f) return
            val current = if (seeded) null else shown
            seeded = false
            // Sin GPS por un rato (túnel, al volver de los ajustes) puede llegar una ubicación por WiFi con mucho
            // error: no reemplaza la última buena, salvo que lleve más de un minuto sin GPS y estés claramente lejos.
            if (current != null && loc.provider != LocationManager.GPS_PROVIDER && accNow > 50f &&
                (!current.hasAccuracy() || current.accuracy < accNow) &&
                (now - lastGpsAt < 60_000 || current.distanceTo(loc) < accNow * 2f + 50f)
            ) return

            // Llegan datos de 2 fuentes (GPS y combinado): no más de una posición cada ~0,8 s
            if (current != null && now - lastAcceptAt < 800 && loc.provider != current.provider) return
            val prev = current
            // Con el chip se nota hasta el trancón (~3 km/h); calculada, desde ~5 km/h
            val moving = speedMs >= if (chip) 0.8f else 1.4f
            // Punto mucho menos preciso que el que ya tenemos (p. ej. de la red con 100 m de error): no mueve el carro
            if (prev != null && !moving && prev.hasAccuracy() && accNow > maxOf(30f, prev.accuracy * 2f) && ageSec(prev) < 60) return
            if (prev != null && !moving) {
                // Anti-temblor estando quieto, pero con tope: nunca ignora más de 25 m
                val acc = if (loc.hasAccuracy()) loc.accuracy else 15f
                // Quieto: el GPS "baila" 5–20 m solo. Se ignora ese baile (margen firme)...
                val jitter = (acc * 3f).coerceIn(15f, 25f)
                // Se compara con el PROMEDIO de las lecturas estando quieto (no con una sola, que también baila)
                if (!anchorOn) { anchorLat = prev.latitude; anchorLng = prev.longitude; anchorOn = true }
                anchorLat += (loc.latitude - anchorLat) * 0.1
                anchorLng += (loc.longitude - anchorLng) * 0.1
                val out = FloatArray(1)
                Location.distanceBetween(anchorLat, anchorLng, loc.latitude, loc.longitude, out)
                val d = out[0]
                // ...pero si cada lectura se aleja MÁS que la anterior (2 seguidas), es que arrancaste:
                // la flecha se mueve de una, sin esperar a que se pase el margen
                val departing = d > 8f && d > lastRawDist + 2f
                departStreak = if (departing) departStreak + 1 else 0
                lastRawDist = d
                val started = departStreak >= 3
                if (d < jitter && !started) {
                    _speedKmh.value = 0
                    // Se había calculado de más y resulta que estás quieto: vuelve a la posición buena
                    if (estimating) {
                        estimating = false
                        _location.value = Location(prev).apply { speed = 0f; elapsedRealtimeNanos = loc.elapsedRealtimeNanos }
                    }
                    return
                }
            }
            // Saltos imposibles (más lejos de lo que alcanzarías a andar): se ignoran, salvo que se repitan 3 veces
            if (prev != null) {
                val dt = ((loc.elapsedRealtimeNanos - prev.elapsedRealtimeNanos) / 1e9f).coerceAtLeast(0.5f)
                val prevSpeed = if (prev.hasSpeed()) prev.speed else 0f
                // Si no sabemos la velocidad, se asume que puedes ir hasta ~120 km/h (no se bota un punto bueno)
                val spd = maxOf(prevSpeed, speedMs).let { if (it < 1f) 33f else it * 1.8f }
                val maxJump = maxOf(40f, spd * dt + accNow + 15f)
                if (prev.distanceTo(loc) > maxJump && outliers < 2) { outliers++; return }
            }
            outliers = 0
            // Suavizado: andando, la flecha se mueve parejo en vez de a brincos (mezcla con la posición anterior)
            if (prev != null && moving && prev.distanceTo(loc) < 60f && now - lastAcceptAt < 2500) {
                val a = if (accNow <= 12f) 0.95 else 0.8   // poco suavizado: cada punto de suavizado es atraso
                loc.latitude = prev.latitude + (loc.latitude - prev.latitude) * a
                loc.longitude = prev.longitude + (loc.longitude - prev.longitude) * a
            }
            if (!moving && prev != null && prev.hasBearing()) loc.bearing = prev.bearing
            else if (moving && !loc.hasBearing() && prev != null && prev.distanceTo(loc) > 3f) loc.bearing = prev.bearingTo(loc)
            lastAcceptAt = now
            lastRawDist = 0f; departStreak = 0; anchorOn = false
            loc.speed = if (moving) speedMs else 0f
            estimating = false; real = loc
            _location.value = loc
            if (loc.provider == LocationManager.GPS_PROVIDER) saveLast(loc, now)
            _speedKmh.value = if (moving) (speedMs * 3.6f).toInt() else 0
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        running = true
        startedAt = android.os.SystemClock.elapsedRealtime()
        ticker.removeCallbacks(tick); ticker.postDelayed(tick, 3000)
        ticker.removeCallbacks(coaster); ticker.postDelayed(coaster, 1000)
        val ctx = appContext
        val fine = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        preciseDenied = !fine
        runCatching {
            val last = listOfNotNull(
                runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull(),
                runCatching { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull(),
            ).maxByOrNull { it.elapsedRealtimeNanos }
            if (last != null && _location.value == null) _location.value = last
            // Mientras llega el GPS se muestra dónde quedó el carro, no el planeta
            if (_location.value == null) loadLast()?.let { _location.value = it; seeded = true }
        }
        googleFineAt = 0L; back.reset(); helpChip(startedAt)
        googleOn = fine && askGoogle()
        if (!googleOn) startDirect(fine)
        if (running && !fine) _status.value = "⚠ La ubicación está en APROXIMADA: cámbiala a PRECISA"
    }

    companion object {
        const val GUESSED = "calculada"            // con ayuda de una lectura imprecisa
        const val BLIND = "calculada a ciegas"     // el GPS está callado: solo con la velocidad que traías
    }
    private var googleSteady = 0
    private fun stopDirect() {
        directOn = false; googleSteady = 0; chipTrusted = false; chipSpeed = -1f
        runCatching { lm.removeUpdates(listener) }
        runCatching { lm.removeNmeaListener(nmeaListener) }
        runCatching { lm.unregisterGnssStatusCallback(gnss) }
    }
    private var googleOn = false
    private val store = appContext.getSharedPreferences("joy_last_pos", Context.MODE_PRIVATE)
    private var savedAt = 0L
    private var seeded = false   // lo que se ve es la posición guardada, no una lectura

    private fun saveLast(l: Location, now: Long) {
        if (savedAt != 0L && now - savedAt < 10_000) return
        savedAt = now
        store.edit().putString("lat", l.latitude.toString()).putString("lng", l.longitude.toString())
            .putFloat("dir", if (l.hasBearing()) l.bearing else -1f).apply()
    }
    private fun loadLast(): Location? {
        val lat = store.getString("lat", null)?.toDoubleOrNull() ?: return null
        val lng = store.getString("lng", null)?.toDoubleOrNull() ?: return null
        return Location("guardada").apply {
            latitude = lat; longitude = lng; accuracy = 100f
            val d = store.getFloat("dir", -1f); if (d >= 0f) bearing = d
        }
    }

    private fun askGoogle(): Boolean = google.start(::onGoogle) { if (running) { googleOn = false; startDirect(!preciseDenied) } }

    /** GPS directo de Android (respaldo). */
    @SuppressLint("MissingPermission")
    private fun startDirect(fine: Boolean) {
        if (directOn) return
        directOn = true
        // Datos crudos del chip: solo con el GPS directo
        if (fine) runCatching { lm.addNmeaListener(nmeaListener, android.os.Handler(Looper.getMainLooper())) }
        if (fine) runCatching { lm.registerGnssStatusCallback(gnss, android.os.Handler(Looper.getMainLooper())) }
        // Cada proveedor por separado: si uno falla, los otros siguen funcionando
        var any = false
        if (fine && lm.allProviders.contains(LocationManager.GPS_PROVIDER)) {
            any = any or runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper()) }.isSuccess
        }
        if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
            any = any or runCatching { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 0f, listener, Looper.getMainLooper()) }.isSuccess
        }
        if (!any) { running = false; directOn = false; _status.value = "No hay permiso de ubicación" }
    }

    fun stop() {
        running = false
        ticker.removeCallbacks(tick); ticker.removeCallbacks(coaster)
        directOn = false
        google.stop()
        runCatching { lm.removeUpdates(listener) }
        runCatching { lm.removeNmeaListener(nmeaListener) }
        runCatching { lm.unregisterGnssStatusCallback(gnss) }
    }

    /**
     * Al volver a la app (por ejemplo, de dar un permiso en los ajustes de Android): se vuelve a pedir el GPS.
     * Mientras estás afuera Android puede soltarlo sin avisar. La última posición se conserva.
     */
    fun onAppResumed() {
        // Si está llegando bien no se toca: reiniciarlo a cada rato lo demora
        if (running && cbAt > 0L && android.os.SystemClock.elapsedRealtime() - cbAt < 3000) return
        stop()
        hist.clear(); outliers = 0; departStreak = 0; lastRawDist = 0f; anchorOn = false; chipStuck = 0
        start()
    }

    /** Vuelve a arrancar (por ejemplo después de dar el permiso). */
    fun restart() { stop(); start() }
}
