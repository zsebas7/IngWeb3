package ar.com.gaslogix.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Fila del monitor de órdenes: solo los datos que muestra el listado. La patente puede ser null (camión
 * identificado solo por código externo) y los últimos valores son null mientras no llegó ninguna lectura.
 */
public record OrdenListadoResponse(Long numeroOrden, int estado, String patente, BigDecimal preset,
		BigDecimal ultimaMasaAcumulada, BigDecimal ultimaTemperatura, BigDecimal ultimaDensidad,
		BigDecimal ultimoCaudal, LocalDateTime fechaInicioCarga, LocalDateTime fechaUltimoDato,
		LocalDateTime fechaRecepcion, LocalDateTime fechaCargaPrevista) {
}
