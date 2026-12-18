# Reconocimiento de voz sin internet (Vosk usa JNA por reflexión)
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-dontwarn java.awt.**
-dontwarn com.sun.jna.**
-dontwarn org.vosk.**
# Servicio de notificaciones (música)
-keep class com.yeison.joylauncher.media.MediaListenerService { *; }
# Mapa de Mapbox
-keep class com.mapbox.** { *; }
-dontwarn com.mapbox.**
