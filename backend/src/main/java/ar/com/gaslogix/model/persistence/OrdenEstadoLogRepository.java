package ar.com.gaslogix.model.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ar.com.gaslogix.model.Orden;
import ar.com.gaslogix.model.OrdenEstadoLog;
import ar.com.gaslogix.model.dto.CambioEstadoResponse;

@Repository
public interface OrdenEstadoLogRepository extends JpaRepository<OrdenEstadoLog, Long> {

	// Historial de la orden para la línea de tiempo: arma el DTO en una consulta, con el username (JOIN al usuario,
	// sin cargar sus datos ni roles). Desempata por id: en la misma fecha, el orden en que se registraron
	@Query("SELECT new ar.com.gaslogix.model.dto.CambioEstadoResponse(l.estadoAnterior, l.estadoNuevo, l.fecha, "
			+ "u.username, l.observaciones) FROM OrdenEstadoLog l JOIN l.usuario u WHERE l.orden = :orden "
			+ "ORDER BY l.fecha, l.id")
	List<CambioEstadoResponse> historial(@Param("orden") Orden orden);
}
