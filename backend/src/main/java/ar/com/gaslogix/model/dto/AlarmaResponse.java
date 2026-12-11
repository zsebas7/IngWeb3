package ar.com.gaslogix.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import ar.com.gaslogix.model.Alarma;
import ar.com.gaslogix.model.EstadoAlarma;

/**
 * Alarma de temperatura para la API: datos de la lectura que la disparó y, si está aceptada, quién la aceptó
 * (username), cuándo y con qué observación. usuarioAcepto, fechaAceptacion y observacion son null mientras está
 * pendiente.
 */
public record AlarmaResponse(Long id, Long numeroOrden, BigDecimal temperatura, BigDecimal masaAcumulada,
		BigDecimal densidad, BigDecimal caudal, LocalDateTime fecha, EstadoAlarma estado, String usuarioAcepto,
		LocalDateTime fechaAceptacion, String observacion) {

	/** Arma la respuesta desde la entidad (al crearla o aceptarla; el listado la arma en la consulta). */
	public static AlarmaResponse desde(Alarma a) {
		return new AlarmaResponse(a.getId(), a.getOrden().getNumeroOrden(), a.getTemperatura(), a.getMasaAcumulada(),
				a.getDensidad(), a.getCaudal(), a.getFecha(), a.getEstado(),
				a.getUsuarioAcepto() != null ? a.getUsuarioAcepto().getUsername() : null, a.getFechaAceptacion(),
				a.getObservacion());
	}
}
