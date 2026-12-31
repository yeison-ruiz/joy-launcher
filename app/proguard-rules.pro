# Reconocimiento de voz sin internet (Vosk usa JNA por reflexión)
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-dontwarn java.awt.**
-dontwarn com.sun.jna.**
-dontwarn org.vosk.**
# Servicio de notificaciones (música)
-keep class com.yeison.joylauncher.media.MediaListenerService { *; }
# Mapa libre (MapLibre llama a Java desde su motor)
-keep class org.maplibre.** { *; }
-dontwarn org.maplibre.**

# Voz natural (el motor busca sus clases por nombre)
-keep class com.k2fsa.** { *; }
-dontwarn org.apache.commons.**
-dontwarn org.tukaani.**
-dontwarn com.github.luben.**
-dontwarn org.brotli.**
-dontwarn org.objectweb.**
