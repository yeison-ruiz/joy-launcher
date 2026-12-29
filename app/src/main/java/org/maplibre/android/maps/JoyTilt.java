package org.maplibre.android.maps;

import androidx.annotation.NonNull;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdate;
import org.maplibre.android.constants.MapLibreConstants;
import org.maplibre.android.geometry.LatLng;

/**
 * MapLibre para Android no deja inclinar el mapa a más de 60 grados, y con el carro abajo lo recorta a unos 53.
 * El motor sí puede: aquí se le habla directo. Si algún día cambia por dentro, todo sigue igual pero menos inclinado.
 */
public final class JoyTilt {
  private JoyTilt() {}

  /** @return true si el motor aceptó el límite nuevo. */
  public static boolean unlock(@NonNull MapLibreMap map, double max) {
    try {
      java.lang.reflect.Field f = MapLibreMap.class.getDeclaredField("nativeMapView");
      f.setAccessible(true);
      ((NativeMap) f.get(map)).setMaxPitch(max);
      return true;
    } catch (Throwable t) {
      return false;
    }
  }

  /** Mover la cámara con la inclinación exacta, sin el tope de 60. */
  public static CameraUpdate to(double lat, double lng, double zoom, double tilt, double bearing, double[] padding) {
    final CameraPosition p = new CameraPosition(new LatLng(lat, lng), 0.0, zoom, tilt, bearing, 0.0, MapLibreConstants.DEFAULT_FOV, padding);
    return map -> p;
  }
}
