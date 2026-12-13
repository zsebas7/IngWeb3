package ar.com.gaslogix.business;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import ar.com.gaslogix.auth.Usuario;
import ar.com.gaslogix.business.exception.BadPasswordException;
import ar.com.gaslogix.business.exception.BadRequestException;
import ar.com.gaslogix.business.exception.BusinessException;
import ar.com.gaslogix.business.exception.FoundException;
import ar.com.gaslogix.business.exception.InvalidStateException;
import ar.com.gaslogix.business.exception.NotFoundException;
import ar.com.gaslogix.model.Orden;
import ar.com.gaslogix.model.dto.CantidadPorEstadoResponse;
import ar.com.gaslogix.model.dto.ConciliacionResponse;
import ar.com.gaslogix.model.dto.LecturaCargaResponse;
import ar.com.gaslogix.model.dto.OrdenDetalleResponse;
import ar.com.gaslogix.model.dto.OrdenListadoResponse;

public interface IOrdenBusiness {

	// Busca la orden por el número que manda SAP (lo usan todos los puntos a partir del 2)
	public Orden cargarPorNumeroOrden(Long numeroOrden) throws NotFoundException, BusinessException;

	// Punto 1: recibe el JSON de SAP y crea la orden en estado 1 (pendiente de pesaje inicial)
	public Orden recibirOrden(String json, Usuario usuario) throws BadRequestException, FoundException, BusinessException;

	// Punto 2: registra la tara, genera la contraseña de activación y pasa la orden a estado 2
	public Orden registrarPesajeInicial(Long numeroOrden, BigDecimal tara, Usuario usuario)
			throws BadRequestException, NotFoundException, InvalidStateException, BusinessException;

	// Punto 3.a: valida la contraseña de activación de una orden en estado 2 (no cambia el estado)
	public Orden validarPasswordActivacion(Long numeroOrden, Integer password) throws BadRequestException,
			NotFoundException, InvalidStateException, BadPasswordException, BusinessException;

	// Punto 4: cierra una orden en carga (estado 2 con al menos una lectura) y la pasa a estado 3
	public Orden cerrarOrden(Long numeroOrden, Usuario usuario)
			throws NotFoundException, InvalidStateException, BusinessException;

	// Punto 5: registra el pesaje final de una orden cerrada, la pasa a estado 4 y devuelve la conciliación
	public ConciliacionResponse registrarPesajeFinal(Long numeroOrden, BigDecimal pesajeFinal, Usuario usuario)
			throws BadRequestException, NotFoundException, InvalidStateException, BusinessException;

	// Punto 5: consulta la conciliación de una orden finalizada (estado 4). Solo lectura
	public ConciliacionResponse obtenerConciliacion(Long numeroOrden)
			throws NotFoundException, InvalidStateException, BusinessException;

	// Monitor de órdenes: página de órdenes, con filtros opcionales por estado, parte del número de orden y rango
	// de días de la carga prevista (los dos extremos incluidos). Solo lectura
	public Page<OrdenListadoResponse> listar(Integer estado, String numeroOrden, LocalDate desde, LocalDate hasta,
			Pageable pageable) throws BadRequestException, BusinessException;

	// Detalle de una orden: datos, entidades asociadas, fechas, últimos valores e historial de estados. Solo lectura
	public OrdenDetalleResponse obtenerDetalle(Long numeroOrden) throws NotFoundException, BusinessException;

	// Lecturas guardadas en detalle_carga, ordenadas por fecha (para los gráficos). Solo lectura
	public List<LecturaCargaResponse> listarLecturas(Long numeroOrden) throws NotFoundException, BusinessException;

	// Inicio del front: cantidad de órdenes en cada estado, de 1 a 4 (con 0 si no hay). Solo lectura
	public List<CantidadPorEstadoResponse> resumenPorEstado() throws BusinessException;
}
