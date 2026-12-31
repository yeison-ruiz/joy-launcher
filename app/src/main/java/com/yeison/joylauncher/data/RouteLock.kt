package com.yeison.joylauncher.data

/**
 * Decide si el carro va sobre la línea de la ruta. Regla: con ruta puesta va SIEMPRE sobre la línea. Solo se suelta cuando
 * [RouteTracker] ya confirmó que te saliste (y ahí mismo se recalcula), o cuando el seguidor de calles te tiene en otra calle:
 * antes el carro seguía solo por la ruta vieja, hasta 100 m lejos de donde ibas.
 */
class RouteLock {
    fun onRoute(p: Progress?): Boolean = p != null && !p.left && !p.apart
}
