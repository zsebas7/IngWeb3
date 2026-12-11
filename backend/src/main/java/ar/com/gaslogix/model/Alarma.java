package ar.com.gaslogix.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import ar.com.gaslogix.auth.Usuario;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Alarma de temperatura (tabla alarma). Se crea cuando una lectura válida supera alarma.temperatura.umbral y guarda
 * los valores de esa lectura. Queda PENDIENTE hasta que un OPERADOR o ADMIN la acepta; ahí se registra quién,
 * cuándo y con qué observación.
 */
@Entity
@Table(name = "alarma")
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class Alarma {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// Una orden puede tener muchas alarmas en el tiempo (pero una sola pendiente a la vez)
	@ManyToOne
	@JoinColumn(name = "id_orden", nullable = false)
	private Orden orden;

	// Valores de la lectura que disparó la alarma: °C, kg, densidad y kg/h
	@Column(precision = 5, scale = 2, nullable = false)
	private BigDecimal temperatura;

	@Column(precision = 10, scale = 2, nullable = false)
	private BigDecimal masaAcumulada;

	@Column(precision = 6, scale = 4, nullable = false)
	private BigDecimal densidad;

	@Column(precision = 10, scale = 2, nullable = false)
	private BigDecimal caudal;

	// Momento de la lectura que la disparó
	@Column(nullable = false)
	private LocalDateTime fecha;

	// Como texto (PENDIENTE / ACEPTADA). JdbcTypeCode: en MySQL, Hibernate esperaría una columna ENUM y la tabla usa VARCHAR
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 10, nullable = false)
	private EstadoAlarma estado;

	// Usuario logueado que la aceptó; null mientras está pendiente
	@ManyToOne
	@JoinColumn(name = "id_usuario_acepto")
	private Usuario usuarioAcepto;

	private LocalDateTime fechaAceptacion;

	@Column(length = 200)
	private String observacion;
}
