package ar.com.gaslogix.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import ar.com.gaslogix.model.Orden;

/**
 * Fila del monitor de órdenes: solo los datos que muestra el listado. La patente puede ser null (camión
 * identificado solo por código externo) y los últimos valores son null mientras no llegó ninguna lectura.
 * alarmaPendiente: la orden tiene una alarma de temperatura sin aceptar.
 */
public record OrdenListadoResponse(Long numeroOrden, int estado, String patente, BigDecimal preset,
		BigDecimal ultimaMasaAcumulada, BigDecimal ultimaTemperatura, BigDecimal ultimaDensidad,
		BigDecimal ultimoCaudal, LocalDateTime fechaInicioCarga, LocalDateTime fechaUltimoDato,
		LocalDateTime fechaRecepcion, LocalDateTime fechaCargaPrevista, boolean alarmaPendiente) {

	/** Arma la fila desde la entidad: es el mensaje que se publica por WebSocket en /topic/ordenes. */
	public static OrdenListadoResponse desde(Orden o) {
		return new OrdenListadoResponse(o.getNumeroOrden(), o.getEstado(), o.getCamion().getPatente(), o.getPreset(),
				o.getUltimaMasaAcumulada(), o.getUltimaTemperatura(), o.getUltimaDensidad(), o.getUltimoCaudal(),
				o.getFechaInicioCarga(), o.getFechaUltimoDato(), o.getFechaRecepcion(), o.getFechaCargaPrevista(),
				o.isAlarmaPendiente());
	}
}
