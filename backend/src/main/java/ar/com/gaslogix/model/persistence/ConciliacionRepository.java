package ar.com.gaslogix.model.persistence;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ar.com.gaslogix.model.Conciliacion;
import ar.com.gaslogix.model.Orden;

@Repository
public interface ConciliacionRepository extends JpaRepository<Conciliacion, Long> {

	// SELECT ... FROM conciliacion WHERE id_orden = ?
	Optional<Conciliacion> findByOrden(Orden orden);
}
