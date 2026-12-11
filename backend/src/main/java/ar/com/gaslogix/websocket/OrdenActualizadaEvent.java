package ar.com.gaslogix.websocket;

import ar.com.gaslogix.model.dto.OrdenListadoResponse;

/**
 * Una orden recibió una lectura o cambió de estado. Lleva la fila del monitor ya armada dentro de la transacción,
 * así el que publica no vuelve a consultar la base.
 */
public record OrdenActualizadaEvent(OrdenListadoResponse orden) {
}
