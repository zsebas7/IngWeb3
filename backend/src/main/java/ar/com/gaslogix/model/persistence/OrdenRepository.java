package ar.com.gaslogix.model.persistence;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ar.com.gaslogix.model.Orden;
import ar.com.gaslogix.model.dto.OrdenListadoResponse;

@Repository
public interface OrdenRepository extends JpaRepository<Orden, Long> {

	// SELECT ... FROM orden WHERE numero_orden = ?  (los endpoints buscan la orden por el número de SAP)
	Optional<Orden> findByNumeroOrden(Long numeroOrden);

	// SELECT ... FROM orden WHERE codigo_externo = ?
	Optional<Orden> findByCodigoExterno(String codigoExterno);

	// Monitor de órdenes: arma el DTO en una sola consulta (JOIN al camión por la patente), sin cargar las entidades.
	// Estado null = todas. El Pageable agrega el ORDER BY y el LIMIT; countQuery da el total de la página
	@Query(value = "SELECT new ar.com.gaslogix.model.dto.OrdenListadoResponse(o.numeroOrden, o.estado, c.patente, "
			+ "o.preset, o.ultimaMasaAcumulada, o.ultimaTemperatura, o.ultimaDensidad, o.ultimoCaudal, "
			+ "o.fechaInicioCarga, o.fechaUltimoDato, o.fechaRecepcion, o.fechaCargaPrevista) "
			+ "FROM Orden o JOIN o.camion c WHERE (:estado IS NULL OR o.estado = :estado)",
			countQuery = "SELECT COUNT(o) FROM Orden o WHERE (:estado IS NULL OR o.estado = :estado)")
	Page<OrdenListadoResponse> listar(@Param("estado") Integer estado, Pageable pageable);
}
