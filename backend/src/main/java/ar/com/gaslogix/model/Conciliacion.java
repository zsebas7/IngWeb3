package ar.com.gaslogix.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Conciliación de una orden finalizada (tabla conciliacion). Se calcula una sola vez, al registrar el pesaje final:
 * en estado 4 la orden ya no cambia, así que el resultado tampoco.
 */
@Entity
@Table(name = "conciliacion")
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class Conciliacion {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// Una orden tiene una sola conciliación
	@OneToOne
	@JoinColumn(name = "id_orden", nullable = false, unique = true)
	private Orden orden;

	// Kg: pesaje final − tara
	@Column(precision = 10, scale = 2, nullable = false)
	private BigDecimal netoPorBalanza;

	// Kg: neto por balanza − producto cargado (puede ser negativa)
	@Column(precision = 10, scale = 2, nullable = false)
	private BigDecimal diferenciaBalanzaCaudalimetro;

	// °C
	@Column(precision = 5, scale = 2)
	private BigDecimal promedioTemperatura;

	@Column(precision = 6, scale = 4)
	private BigDecimal promedioDensidad;

	// Kg/h
	@Column(precision = 10, scale = 2)
	private BigDecimal promedioCaudal;

	// Momento en que se calculó (el del pesaje final)
	@Column(nullable = false)
	private LocalDateTime fecha;
}
