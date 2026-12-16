# TRANSPORT_POLICY - Politica de transportes de MALLA

Fecha: 2026-12-16. Fuente de verdad: que feature usa que transporte.

## Principio rector

| Regimen | Bandwidth | Latencia | Proposito |
|---|---|---|---|
| BLE mesh | 0.5-3 KB/s | 5-30 s | Supervivencia (todo falla) |
| Internet | 100 KB/s-10 MB/s | 100-500 ms | Confort |

Regla de oro: BLE es canal de emergencia. Solo texto y voz corta.
Si BLE intenta video, se satura, los fragmentos se pierden, el canal de
emergencia queda inutilizado. En un terremoto, eso cuesta vidas.

## Matriz canonica

| Feature | BLE | Internet | Justificacion |
|---|---|---|---|
| Texto | OK | OK | Base |
| Zumbido / typing / ACK | OK | OK | <150 B |
| Audio <=10s | OK | OK | ~27 KB b64 = ~54 frag BLE (30-60 s) |
| Audio >10s | NO | OK | Supera limite BLE |
| Video <=5s | NO | OK | ~330 frag BLE (2-5 min). No viable |
| GIF fullscreen | NO | OK | 500 KB - 2 MB |
| Llamadas audio/video | NO | OK | >24 kbps sostenidos |
| Invitacion / X3DH / reset | OK | OK | Control, <1 KB |

## Limites duros (MeshFlags)

    const val BLE_MAX_AUDIO_MS: Long = 10_000L
    const val BLE_MAX_AUDIO_BYTES: Int = 25_000

Enforcement (defense in depth):
  1. UI deshabilita boton video si solo BLE activo.
  2. TransportManager.send rechaza envio que excede limite duro.
  3. Receptor rechaza audio/video excedido por BLE.

## Referencias industria

Meshtastic (LoRa): solo texto + GPS. APRS: texto corto + posicion.
Signal: multimedia sobre internet; texto siempre. Matrix: cualquier contenido
sobre internet. MALLA suma voz <=10s al minimo indispensable.

Cualquier cambio de politica: sesion de arquitectura + actualizar este archivo.
