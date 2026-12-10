package ar.com.gaslogix.model.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ar.com.gaslogix.model.DetalleCarga;
import ar.com.gaslogix.model.Orden;
import ar.com.gaslogix.model.dto.LecturaCargaResponse;

@Repository
public interface DetalleCargaRepository extends JpaRepository<DetalleCarga, Long> {

	// Promedios para la conciliación: el AVG lo calcula MySQL. JPQL devuelve AVG como Double (null si no hay filas)
	@Query("SELECT AVG(d.temperatura) FROM DetalleCarga d WHERE d.orden = :orden")
	Double promedioTemperatura(@Param("orden") Orden orden);

	@Query("SELECT AVG(d.densidad) FROM DetalleCarga d WHERE d.orden = :orden")
	Double promedioDensidad(@Param("orden") Orden orden);

	@Query("SELECT AVG(d.caudal) FROM DetalleCarga d WHERE d.orden = :orden")
	Double promedioCaudal(@Param("orden") Orden orden);

	// Lecturas para los gráficos del detalle, de la más vieja a la más nueva. Una consulta que arma el DTO
	// (usa el índice (id_orden, fecha)); no se pagina: con una lectura cada 10 s, una hora de carga son ~360 filas.
	// Desempata por id: con una frecuencia de 0 s puede haber varias lecturas en el mismo segundo
	@Query("SELECT new ar.com.gaslogix.model.dto.LecturaCargaResponse(d.fecha, d.masaAcumulada, d.densidad, "
			+ "d.temperatura, d.caudal) FROM DetalleCarga d WHERE d.orden = :orden ORDER BY d.fecha, d.id")
	List<LecturaCargaResponse> lecturas(@Param("orden") Orden orden);
}
