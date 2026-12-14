package ar.com.gaslogix.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import ar.com.gaslogix.auth.Usuario;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * Configuración de la alarma de temperatura (tabla configuracion_alarma, una sola fila): a partir de qué temperatura
 * se dispara y a quiénes se manda el mail. Guarda quién la cambió por última vez y cuándo.
 */
@Entity
@Table(name = "configuracion_alarma")
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class ConfiguracionAlarma {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// °C: una lectura por encima de este valor dispara la alarma
	@Column(name = "umbral_temperatura", precision = 5, scale = 2, nullable = false)
	private BigDecimal umbralTemperatura;

	// Mails separados por coma (vacío = no se manda mail)
	@Column(length = 1000, nullable = false)
	private String destinatarios;

	@ManyToOne
	@JoinColumn(name = "id_usuario_modificacion")
	private Usuario usuarioModificacion;

	private LocalDateTime fechaModificacion;

	// Los destinatarios como lista (no es una columna: se arma a partir de destinatarios)
	public List<String> listaDestinatarios() {
		if (destinatarios == null || destinatarios.isBlank()) {
			return List.of();
		}
		return Arrays.stream(destinatarios.split(",")).map(String::trim).filter(d -> !d.isEmpty()).toList();
	}
}
