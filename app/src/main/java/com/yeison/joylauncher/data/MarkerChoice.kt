package com.yeison.joylauncher.data

/**
 * ¿Carrito 3D o flecha? Empieza con el carrito y mide solo, andando, cuántos cuadros por segundo dibuja el mapa.
 * Si va lento prueba con la flecha: si con ella mejora de verdad, se queda la flecha; si no mejora,
 * el carrito no tenía la culpa y vuelve.
 * Con [smooth] (bordes suavizados) y lento, la próxima vez prende sin suavizado antes de descartar el carrito.
 * Con [withLights], lo primero que se apaga son las luces: el carrito es lo último que se quita.
 */
class MarkerChoice(startWithCar: Boolean = true, withLights: Boolean = false, private val smooth: Boolean = false) {
    var lights = startWithCar && withLights
        private set
    var car = startWithCar
        private set
    /** Ya se decidió por la flecha (se recuerda para no repetir la prueba cada vez que prendes). */
    var settledOnArrow = !startWithCar
        private set
    /** El suavizado pesa mucho aquí: apagarlo desde la próxima vez que prenda (el mapa no lo cambia andando). */
    var tooSmooth = false
        private set
    /** Guardar la flecha para siempre: solo si fue lento sin suavizado, que si no la culpa pudo ser de él. */
    val keepArrow get() = settledOnArrow && !smooth
    private var settled = !startWithCar
    private var skip = WARM_UP
    private var seconds = 0
    private var frames = 0
    private var carFps = 0.0

    /** Un segundo más. @param drawn cuadros dibujados  @param moving vas andando con el mapa siguiéndote. */
    fun second(drawn: Int, moving: Boolean) {
        if (settled || !moving) return   // quieto el mapa casi no dibuja: no dice nada
        if (skip > 0) { skip--; return }
        seconds++; frames += drawn
        if (seconds < WINDOW) return
        val fps = frames.toDouble() / seconds
        seconds = 0; frames = 0
        if (car) {
            if (fps < SLOW) { if (lights) lights = false else { tooSmooth = smooth; carFps = fps; car = false }; skip = WARM_UP }
        } else {
            settled = true
            if (fps >= carFps * BETTER) settledOnArrow = true else car = true
        }
    }

    companion object {
        const val WARM_UP = 10     // segundos sin contar: mientras cargan las calles siempre va lento
        const val WINDOW = 20
        const val SLOW = 12.0      // el mapa dibuja máximo 24
        const val BETTER = 1.25
    }
}
