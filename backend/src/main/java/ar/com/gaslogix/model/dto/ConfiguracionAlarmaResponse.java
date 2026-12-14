package ar.com.gaslogix.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import ar.com.gaslogix.model.ConfiguracionAlarma;

/**
 * Configuración de la alarma de temperatura (GET y PUT /configuracion/alarma). usuarioModificacion y
 * fechaModificacion son null si nunca se editó desde el sistema.
 */
public record ConfiguracionAlarmaResponse(BigDecimal umbral, List<String> destinatarios, String usuarioModificacion,
		LocalDateTime fechaModificacion) {

	public static ConfiguracionAlarmaResponse desde(ConfiguracionAlarma c) {
		return new ConfiguracionAlarmaResponse(c.getUmbralTemperatura(), c.listaDestinatarios(),
				c.getUsuarioModificacion() != null ? c.getUsuarioModificacion().getUsername() : null,
				c.getFechaModificacion());
	}
}
