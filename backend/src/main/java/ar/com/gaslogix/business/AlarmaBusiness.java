package ar.com.gaslogix.business;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.com.gaslogix.auth.Usuario;
import ar.com.gaslogix.business.event.AlarmaAceptadaEvent;
import ar.com.gaslogix.business.event.AlarmaCreadaEvent;
import ar.com.gaslogix.business.exception.BadRequestException;
import ar.com.gaslogix.business.exception.BusinessException;
import ar.com.gaslogix.business.exception.InvalidStateException;
import ar.com.gaslogix.business.exception.NotFoundException;
import ar.com.gaslogix.model.Alarma;
import ar.com.gaslogix.model.EstadoAlarma;
import ar.com.gaslogix.model.Orden;
import ar.com.gaslogix.model.dto.AlarmaResponse;
import ar.com.gaslogix.model.dto.DatoCargaRequest;
import ar.com.gaslogix.model.dto.OrdenListadoResponse;
import ar.com.gaslogix.model.persistence.AlarmaRepository;
import ar.com.gaslogix.model.persistence.OrdenRepository;
import ar.com.gaslogix.websocket.OrdenActualizadaEvent;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
public class AlarmaBusiness implements IAlarmaBusiness {

	// Campos por los que se puede ordenar el listado (atributos de Alarma)
	private static final Set<String> ORDEN_PERMITIDO = Set.of("fecha", "temperatura", "estado", "fechaAceptacion");

	private static final int LARGO_MAXIMO_OBSERVACION = 200;
	/** Fecha en los mensajes de error (la misma forma que muestra el front). */
	private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

	@Autowired
	private AlarmaRepository alarmaDAO;

	@Autowired
	private OrdenRepository ordenDAO;

	@Autowired
	private ApplicationEventPublisher eventPublisher;

	// Umbral de temperatura (°C): lo cambia el ADMIN desde el front y se lee de memoria, sin consultar la base
	@Autowired
	private IConfiguracionAlarmaBusiness configuracionBusiness;

	/**
	 * Sin @Transactional propio: corre dentro de la transacción de la lectura (CargaBusiness.recibirDatoCarga). Si
	 * algo falla, se deshacen juntas la lectura y la alarma. No guarda la orden: marca alarmaPendiente y el save de
	 * la lectura lo guarda en el mismo UPDATE.
	 */
	@Override
	public boolean evaluarLectura(Orden orden, DatoCargaRequest dato, LocalDateTime fecha) throws BusinessException {
		BigDecimal umbral = configuracionBusiness.load().getUmbralTemperatura();
		// "Por encima" del umbral: igual al umbral no dispara
		if (dato.temperatura().compareTo(umbral) <= 0) {
			return false;
		}
		// No se repite: mientras haya una pendiente, las lecturas calientes se aceptan pero no crean otra alarma
		if (orden.isAlarmaPendiente()) {
			return false;
		}
		Alarma alarma = new Alarma();
		alarma.setOrden(orden);
		alarma.setTemperatura(dato.temperatura());
		alarma.setMasaAcumulada(dato.masaAcumulada());
		alarma.setDensidad(dato.densidad());
		alarma.setCaudal(dato.caudal());
		alarma.setFecha(fecha);
		alarma.setEstado(EstadoAlarma.PENDIENTE);
		alarma = alarmaDAO.save(alarma);
		orden.setAlarmaPendiente(true);
		log.warn("Alarma de temperatura en la orden {}: {} °C (umbral {} °C)", orden.getNumeroOrden(),
				dato.temperatura(), umbral);
		// Lo escuchan el mail (Final 08) y el WebSocket (Final 09), recién después del commit
		eventPublisher.publishEvent(new AlarmaCreadaEvent(AlarmaResponse.desde(alarma)));
		return true;
	}

	// Solo lectura: la consulta arma el DTO directamente
	@Override
	public Page<AlarmaResponse> listar(String estado, String numeroOrden, Pageable pageable)
			throws BadRequestException, BusinessException {
		EstadoAlarma estadoAlarma = null;
		if (estado != null && !estado.isBlank()) {
			try {
				estadoAlarma = EstadoAlarma.valueOf(estado.trim().toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException e) {
				throw BadRequestException.builder().message("El estado debe ser PENDIENTE o ACEPTADA").build();
			}
		}
		// Texto vacío = sin filtro. Solo dígitos: el número se busca como texto con LIKE (igual que el monitor)
		if (numeroOrden != null && numeroOrden.isBlank()) {
			numeroOrden = null;
		}
		if (numeroOrden != null && !numeroOrden.matches("\\d+")) {
			throw BadRequestException.builder().message("El número de orden solo puede tener dígitos").build();
		}
		for (Sort.Order orden : pageable.getSort()) {
			if (!ORDEN_PERMITIDO.contains(orden.getProperty())) {
				throw BadRequestException.builder().message("No se puede ordenar por '" + orden.getProperty()
						+ "'. Opciones: fecha, temperatura, estado, fechaAceptacion").build();
			}
		}
		// Desempate por id (la más nueva primero): dos alarmas pueden tener la misma fecha, y sin un orden único
		// una alarma podría repetirse o saltearse entre páginas
		pageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
				pageable.getSort().and(Sort.by(Sort.Direction.DESC, "id")));
		try {
			return alarmaDAO.listar(estadoAlarma, numeroOrden, pageable);
		} catch (Exception e) {
			log.error(e.getMessage(), e);
			throw BusinessException.builder().ex(e).build();
		}
	}

	/**
	 * Validaciones, en este orden: observación de más de 200 caracteres (400) → alarma inexistente (404) → alarma ya
	 * aceptada (409). Alarma aceptada y orden sin alarma pendiente en una sola transacción. Se puede aceptar en
	 * cualquier estado de la orden: la alarma no bloquea el cierre ni el pesaje final.
	 */
	@Override
	@Transactional(rollbackFor = Exception.class)
	public AlarmaResponse aceptar(Long id, String observacion, Usuario usuario)
			throws BadRequestException, NotFoundException, InvalidStateException, BusinessException {
		if (observacion != null && observacion.isBlank()) {
			observacion = null;
		}
		if (observacion != null && observacion.trim().length() > LARGO_MAXIMO_OBSERVACION) {
			throw BadRequestException.builder()
					.message("La observación puede tener hasta " + LARGO_MAXIMO_OBSERVACION + " caracteres").build();
		}
		Alarma alarma = cargarPorId(id);
		if (alarma.getEstado() == EstadoAlarma.ACEPTADA) {
			throw InvalidStateException.builder().message("La alarma " + id + " ya fue aceptada por "
					+ alarma.getUsuarioAcepto().getUsername() + " el " + alarma.getFechaAceptacion().format(FORMATO_FECHA))
					.build();
		}

		try {
			alarma.setEstado(EstadoAlarma.ACEPTADA);
			alarma.setUsuarioAcepto(usuario);
			alarma.setFechaAceptacion(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
			alarma.setObservacion(observacion != null ? observacion.trim() : null);
			alarma = alarmaDAO.save(alarma);

			// La orden puede volver a disparar una alarma con la próxima lectura que supere el umbral
			Orden orden = alarma.getOrden();
			orden.setAlarmaPendiente(false);
			orden = ordenDAO.save(orden);
			// El monitor actualiza la marca de alarma de la orden (se publica recién después del commit)
			eventPublisher.publishEvent(new OrdenActualizadaEvent(OrdenListadoResponse.desde(orden)));
			// Las pantallas de alarmas y el contador del header se enteran de la aceptación
			AlarmaResponse aceptada = AlarmaResponse.desde(alarma);
			eventPublisher.publishEvent(new AlarmaAceptadaEvent(aceptada));
			return aceptada;
		} catch (Exception e) {
			log.error(e.getMessage(), e);
			throw BusinessException.builder().ex(e).build();
		}
	}

	private Alarma cargarPorId(Long id) throws NotFoundException, BusinessException {
		Optional<Alarma> r;
		try {
			r = alarmaDAO.findById(id);
		} catch (Exception e) {
			log.error(e.getMessage(), e);
			throw BusinessException.builder().ex(e).build();
		}
		if (r.isEmpty()) {
			throw NotFoundException.builder().message("No existe la alarma " + id).build();
		}
		return r.get();
	}
}
