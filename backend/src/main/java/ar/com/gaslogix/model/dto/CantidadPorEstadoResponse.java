package ar.com.gaslogix.model.dto;

/**
 * Cantidad de órdenes en un estado, para la página de inicio del front.
 */
public record CantidadPorEstadoResponse(int estado, long cantidad) {
}
