package ar.com.gaslogix.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Lectura guardada en detalle_carga, para los gráficos del detalle. Masa en kg, temperatura en °C y caudal en kg/h.
 */
public record LecturaCargaResponse(LocalDateTime fecha, BigDecimal masaAcumulada, BigDecimal densidad,
		BigDecimal temperatura, BigDecimal caudal) {
}
