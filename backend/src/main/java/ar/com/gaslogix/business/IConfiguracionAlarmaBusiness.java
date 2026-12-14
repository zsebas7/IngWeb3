package ar.com.gaslogix.business;

import ar.com.gaslogix.auth.Usuario;
import ar.com.gaslogix.business.exception.BadRequestException;
import ar.com.gaslogix.business.exception.BusinessException;
import ar.com.gaslogix.model.ConfiguracionAlarma;
import ar.com.gaslogix.model.dto.ConfiguracionAlarmaRequest;

public interface IConfiguracionAlarmaBusiness {

	// Configuración actual (de memoria; la primera vez la lee de la base o la crea con application.properties)
	public ConfiguracionAlarma load() throws BusinessException;

	// Cambia umbral y destinatarios (solo ADMIN). Registra quién y cuándo. Vale desde la lectura siguiente
	public ConfiguracionAlarma update(ConfiguracionAlarmaRequest pedido, Usuario usuario)
			throws BadRequestException, BusinessException;
}
