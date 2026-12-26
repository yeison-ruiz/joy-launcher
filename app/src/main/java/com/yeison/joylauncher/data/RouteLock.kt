package com.yeison.joylauncher.data

/**
 * Decide si la flecha va pegada a la ruta o se suelta (porque de verdad te saliste).
 * Un brinco suelto del GPS no la suelta: hacen falta 4 lecturas seguidas a más de 60 m.
 * Vuelve a pegarse cuando estás a menos de 35 m.
 */
class RouteLock {
    private var streak = 0
    private var last: Progress? = null
    private var lastResult = false

    fun onRoute(p: Progress?): Boolean {
        if (p == null) { streak = 0; last = null; lastResult = false; return false }
        if (p === last) return lastResult   // misma lectura: no se cuenta dos veces
        last = p
        if (p.doubtful) { lastResult = lastResult || streak < 4; return lastResult }   // GPS dudoso: no decide nada
        if (p.offRouteMeters > 60) streak++ else if (p.offRouteMeters < 35) streak = 0
        lastResult = streak < 4
        return lastResult
    }
}
