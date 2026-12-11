package ar.com.gaslogix.model.dto;

import java.time.LocalDateTime;

/**
 * Un cambio de estado de la orden (fila de orden_estado_log) para la línea de tiempo del detalle: quién lo hizo
 * y cuándo. estadoAnterior es null en la recepción de la orden.
 */
public record CambioEstadoResponse(Integer estadoAnterior, int estadoNuevo, LocalDateTime fecha, String usuario,
		String observaciones) {
}
