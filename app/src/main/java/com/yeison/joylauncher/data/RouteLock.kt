package com.yeison.joylauncher.data

/**
 * Decide si el carro va sobre la línea de la ruta. Regla: con ruta puesta va SIEMPRE sobre la línea. Solo se suelta cuando
 * [RouteTracker] ya confirmó que te saliste de verdad (y ahí mismo se recalcula); un GPS corrido no lo saca.
 */
class RouteLock {
    fun onRoute(p: Progress?): Boolean = p != null && !p.left
}
