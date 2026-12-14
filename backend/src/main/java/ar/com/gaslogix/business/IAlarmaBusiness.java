package ar.com.gaslogix.business;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import ar.com.gaslogix.auth.Usuario;
import ar.com.gaslogix.business.exception.BadRequestException;
import ar.com.gaslogix.business.exception.BusinessException;
import ar.com.gaslogix.business.exception.InvalidStateException;
import ar.com.gaslogix.business.exception.NotFoundException;
import ar.com.gaslogix.model.Orden;
import ar.com.gaslogix.model.dto.AlarmaResponse;
import ar.com.gaslogix.model.dto.DatoCargaRequest;

public interface IAlarmaBusiness {

	// Se llama desde la recepción de una lectura válida, dentro de su transacción y antes de guardar la orden.
	// Si la temperatura supera el umbral y la orden no tiene una alarma pendiente, crea una. Devuelve si la creó
	public boolean evaluarLectura(Orden orden, DatoCargaRequest dato, LocalDateTime fecha) throws BusinessException;

	// Página de alarmas con filtros opcionales por estado (PENDIENTE / ACEPTADA) y parte del número de orden
	public Page<AlarmaResponse> listar(String estado, String numeroOrden, Pageable pageable)
			throws BadRequestException, BusinessException;

	// Acepta una alarma pendiente: guarda el usuario logueado, la fecha y la observación (opcional)
	public AlarmaResponse aceptar(Long id, String observacion, Usuario usuario)
			throws BadRequestException, NotFoundException, InvalidStateException, BusinessException;
}
