package com.malla.mvp.core.config

/**
 * Feature flags para controlar qué subsistemas de la app están activos.
 *
 * Objetivo: poder aislar canales durante diagnóstico sin recompilar varias veces
 * ni borrar código. Reactivar un canal = cambiar un `false` por `true` en este archivo.
 *
 * Estado actual (Iteración 7): modo minimalista "BLE + TCP LAN".
 * Los canales de más alto nivel (WebRTC, Wi-Fi Direct) y el sistema legacy
 * (MeshConnector, GlobalTransport, CascadeRouter, DHT) quedan apagados hasta
 * que la base esté estable.
 */
object MeshFlags {
    /** BLE (BleManager + BleTransport + ProximityEngine BLE scan). Núcleo del mesh local. */
    const val enableBle: Boolean = true

    /** TCP en misma red WiFi (NetworkService + DiscoveryService mDNS). */
    const val enableTcpLan: Boolean = true

    /** WebRTC sobre internet (WebRtcDataManager + SignalClient). Escrito pero no cableado aún. */
    const val enableWebRtc: Boolean = false

    /** Wi-Fi Direct de alto ancho de banda. Se enciende bajo demanda cuando se active. */
    const val enableWifiDirect: Boolean = false

    /** DHT (directorio distribuido). Tiene bug conocido de IP pública. */
    const val enableDht: Boolean = false

    /** Sistema legacy: MeshConnector + GlobalTransport + CascadeRouter. */
    const val enableLegacyTransport: Boolean = false

    /**
     * WebRTC DataChannel como transporte de mensajes (WebRtcDataManager + SignalClient).
     * Requiere servidor de señalización (SIGNAL_SERVER_URL) y opcionalmente TURN.
     * Gateado por separado de enableLegacyTransport para activar solo el canal WebRTC
     * sin arrastrar MeshConnector/CascadeRouter/DHT.
     */
    const val enableWebRtcTransport: Boolean = false

    /**
     * Iter 70: transporte de llamadas (WebRtcManager) por internet global vía SignalClient.
     * Separado de enableWebRtcTransport (que gatea mensajería por WebRtcDataManager).
     * false = llamadas usan NetworkService.messages (LAN, actual).
     * true = llamadas usan SignalClient (internet, requiere servidor).
     */
    const val enableWebRtcCallsTransport: Boolean = false

    /**
     * Politica de transportes - limite duro BLE (ver TRANSPORT_POLICY.md).
     * Audio note en BLE: max 10 s / 25 KB. Superar esto = rechazar envio o
     * encolar hasta internet. Referencia de diseno: Meshtastic (solo texto+GPS
     * sobre radio LoRa). Ver TRANSPORT_POLICY.md para matriz completa.
     */
    const val BLE_MAX_AUDIO_MS: Long = 10_000L

    /** ~10 s AAC 16 kbps mono (25 KB raw). Alineado con BLE_MAX_AUDIO_MS. */
    const val BLE_MAX_AUDIO_BYTES: Int = 25_000
}
