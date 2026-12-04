# Enfoque

App Android para concentración e hiperfoco: genera en tiempo real tonos binaurales, isocrónicos y monoaurales, más ruido marrón/rosa/blanco. Suena de fondo (servicio en primer plano) mezclándose con tu música, con notificación para subir/bajar volumen, pausar y apagar. Incluye temporizador.

## Compilar
Requiere JDK 17+ y Android SDK (platform 34, build-tools 34.0.0).

```
echo "sdk.dir=/ruta/al/sdk" > local.properties
keytool -genkeypair -keystore enfoque-release.jks -alias enfoque -keyalg RSA -keysize 2048 -validity 10000 -storepass enfoque123 -keypass enfoque123 -dname "CN=Enfoque"
gradle assembleRelease
```
APK en `app/build/outputs/apk/release/`.

Los efectos de estas frecuencias varían entre personas y la evidencia es limitada.
