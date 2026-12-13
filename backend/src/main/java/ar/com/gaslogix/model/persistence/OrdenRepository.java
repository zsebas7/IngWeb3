package ar.com.gaslogix.model.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ar.com.gaslogix.model.Orden;
import ar.com.gaslogix.model.dto.CantidadPorEstadoResponse;
import ar.com.gaslogix.model.dto.OrdenListadoResponse;

@Repository
public interface OrdenRepository extends JpaRepository<Orden, Long> {

	// SELECT ... FROM orden WHERE numero_orden = ?  (los endpoints buscan la orden por el número de SAP)
	Optional<Orden> findByNumeroOrden(Long numeroOrden);

	// SELECT ... FROM orden WHERE codigo_externo = ?
	Optional<Orden> findByCodigoExterno(String codigoExterno);

	// Filtros del monitor; cada uno se ignora si viene null. numeroOrden: parte del número (se compara como texto).
	// Fechas de carga prevista: desde incluido, hasta excluido (el business pasa el día siguiente al elegido)
	String FILTRO_LISTADO = "WHERE (:estado IS NULL OR o.estado = :estado) "
			+ "AND (:numeroOrden IS NULL OR CAST(o.numeroOrden AS String) LIKE CONCAT('%', :numeroOrden, '%')) "
			+ "AND (:desde IS NULL OR o.fechaCargaPrevista >= :desde) "
			+ "AND (:hasta IS NULL OR o.fechaCargaPrevista < :hasta)";

	// Monitor de órdenes: arma el DTO en una sola consulta (JOIN al camión por la patente), sin cargar las entidades.
	// El Pageable agrega el ORDER BY y el LIMIT; countQuery da el total de la página
	@Query(value = "SELECT new ar.com.gaslogix.model.dto.OrdenListadoResponse(o.numeroOrden, o.estado, c.patente, "
			+ "o.preset, o.ultimaMasaAcumulada, o.ultimaTemperatura, o.ultimaDensidad, o.ultimoCaudal, "
			+ "o.fechaInicioCarga, o.fechaUltimoDato, o.fechaRecepcion, o.fechaCargaPrevista, o.alarmaPendiente) "
			+ "FROM Orden o JOIN o.camion c " + FILTRO_LISTADO,
			countQuery = "SELECT COUNT(o) FROM Orden o " + FILTRO_LISTADO)
	Page<OrdenListadoResponse> listar(@Param("estado") Integer estado, @Param("numeroOrden") String numeroOrden,
			@Param("desde") LocalDateTime desde, @Param("hasta") LocalDateTime hasta, Pageable pageable);

	// Inicio del front: SELECT estado, COUNT(*) FROM orden GROUP BY estado. Un estado sin órdenes no aparece
	@Query("SELECT new ar.com.gaslogix.model.dto.CantidadPorEstadoResponse(o.estado, COUNT(o)) FROM Orden o "
			+ "GROUP BY o.estado")
	List<CantidadPorEstadoResponse> cantidadPorEstado();
}
