package ar.com.gaslogix.business.event;

import ar.com.gaslogix.model.dto.AlarmaResponse;

/**
 * Un usuario aceptó una alarma de temperatura. Lleva la alarma ya aceptada (usuario, fecha y observación) para avisar
 * por WebSocket que bajó el contador de pendientes. Igual que AlarmaCreadaEvent, se escucha AFTER_COMMIT.
 */
public record AlarmaAceptadaEvent(AlarmaResponse alarma) {
}
