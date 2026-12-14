package ar.com.gaslogix.model.persistence;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ar.com.gaslogix.model.ConfiguracionAlarma;

@Repository
public interface ConfiguracionAlarmaRepository extends JpaRepository<ConfiguracionAlarma, Long> {

	// La tabla tiene una sola fila: la primera
	Optional<ConfiguracionAlarma> findFirstByOrderByIdAsc();
}
