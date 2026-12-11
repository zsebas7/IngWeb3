package ar.com.gaslogix.model.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ar.com.gaslogix.model.Alarma;
import ar.com.gaslogix.model.EstadoAlarma;
import ar.com.gaslogix.model.dto.AlarmaResponse;

@Repository
public interface AlarmaRepository extends JpaRepository<Alarma, Long> {

	// Filtros del listado; cada uno se ignora si viene null. numeroOrden: parte del número (igual que el monitor)
	String FILTRO_LISTADO = "WHERE (:estado IS NULL OR a.estado = :estado) "
			+ "AND (:numeroOrden IS NULL OR CAST(o.numeroOrden AS String) LIKE CONCAT('%', :numeroOrden, '%'))";

	// Listado de alarmas: arma el DTO en una sola consulta. LEFT JOIN al usuario porque las pendientes no tienen.
	// El Pageable agrega el ORDER BY y el LIMIT; countQuery da el total de la página
	@Query(value = "SELECT new ar.com.gaslogix.model.dto.AlarmaResponse(a.id, o.numeroOrden, a.temperatura, "
			+ "a.masaAcumulada, a.densidad, a.caudal, a.fecha, a.estado, u.username, a.fechaAceptacion, a.observacion) "
			+ "FROM Alarma a JOIN a.orden o LEFT JOIN a.usuarioAcepto u " + FILTRO_LISTADO,
			countQuery = "SELECT COUNT(a) FROM Alarma a JOIN a.orden o " + FILTRO_LISTADO)
	Page<AlarmaResponse> listar(@Param("estado") EstadoAlarma estado, @Param("numeroOrden") String numeroOrden,
			Pageable pageable);
}
