package ar.com.gaslogix.business;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import ar.com.gaslogix.auth.Usuario;
import ar.com.gaslogix.business.exception.BadRequestException;
import ar.com.gaslogix.business.exception.BusinessException;
import ar.com.gaslogix.model.ConfiguracionAlarma;
import ar.com.gaslogix.model.dto.ConfiguracionAlarmaRequest;
import ar.com.gaslogix.model.persistence.ConfiguracionAlarmaRepository;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
public class ConfiguracionAlarmaBusiness implements IConfiguracionAlarmaBusiness {

	private static final BigDecimal UMBRAL_MINIMO = new BigDecimal("-50");
	private static final BigDecimal UMBRAL_MAXIMO = new BigDecimal("150");
	private static final int MAXIMO_DESTINATARIOS = 10;
	private static final int LARGO_MAXIMO_MAIL = 100;
	// Algo@algo.algo, sin espacios: alcanza para detectar errores de tipeo (el SMTP valida el resto)
	private static final Pattern FORMATO_MAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

	@Autowired
	private ConfiguracionAlarmaRepository configuracionDAO;

	// Valores iniciales: se usan solo la primera vez, cuando la tabla está vacía
	@Value("${alarma.temperatura.umbral:50}")
	private BigDecimal umbralInicial;

	@Value("${alarma.mail.destinatarios:}")
	private String destinatariosIniciales;

	// Copia en memoria: llega una lectura por segundo y la configuración casi nunca cambia. update() la reemplaza
	private volatile ConfiguracionAlarma actual;

	@Override
	public ConfiguracionAlarma load() throws BusinessException {
		ConfiguracionAlarma enMemoria = actual;
		if (enMemoria != null) {
			return enMemoria;
		}
		return cargarDeLaBase();
	}

	// Solo la primera vez. synchronized: dos lecturas simultáneas no crean dos filas
	private synchronized ConfiguracionAlarma cargarDeLaBase() throws BusinessException {
		if (actual != null) {
			return actual;
		}
		try {
			Optional<ConfiguracionAlarma> r = configuracionDAO.findFirstByOrderByIdAsc();
			if (r.isPresent()) {
				actual = r.get();
			} else {
				ConfiguracionAlarma inicial = new ConfiguracionAlarma();
				inicial.setUmbralTemperatura(umbralInicial);
				inicial.setDestinatarios(String.join(",", normalizar(List.of(destinatariosIniciales.split(",")))));
				actual = configuracionDAO.save(inicial);
				log.info("Configuración de la alarma creada con los valores de application.properties: umbral {} °C",
						umbralInicial);
			}
			return actual;
		} catch (Exception e) {
			log.error(e.getMessage(), e);
			throw BusinessException.builder().ex(e).build();
		}
	}

	/**
	 * Validaciones (400): falta el umbral, umbral fuera de -50 a 150 °C o con más de 2 decimales, más de 10
	 * destinatarios o un mail con formato inválido. Los mails se guardan en minúsculas y sin repetidos. Las alarmas
	 * ya pendientes no cambian: el umbral nuevo vale para las lecturas siguientes.
	 */
	@Override
	public ConfiguracionAlarma update(ConfiguracionAlarmaRequest pedido, Usuario usuario)
			throws BadRequestException, BusinessException {
		BigDecimal umbral = pedido != null ? pedido.umbral() : null;
		if (umbral == null) {
			throw BadRequestException.builder().message("Falta el umbral de temperatura").build();
		}
		if (umbral.compareTo(UMBRAL_MINIMO) < 0 || umbral.compareTo(UMBRAL_MAXIMO) > 0) {
			throw BadRequestException.builder()
					.message("El umbral de temperatura debe estar entre " + UMBRAL_MINIMO + " y " + UMBRAL_MAXIMO + " °C")
					.build();
		}
		if (umbral.stripTrailingZeros().scale() > 2) {
			throw BadRequestException.builder().message("El umbral de temperatura admite hasta 2 decimales").build();
		}
		List<String> destinatarios = normalizar(pedido.destinatarios() != null ? pedido.destinatarios() : List.of());
		if (destinatarios.size() > MAXIMO_DESTINATARIOS) {
			throw BadRequestException.builder()
					.message("Se permiten hasta " + MAXIMO_DESTINATARIOS + " destinatarios de mail").build();
		}
		for (String mail : destinatarios) {
			if (mail.length() > LARGO_MAXIMO_MAIL || !FORMATO_MAIL.matcher(mail).matches()) {
				throw BadRequestException.builder().message("El mail '" + mail + "' no es válido").build();
			}
		}

		ConfiguracionAlarma anterior = load();
		try {
			ConfiguracionAlarma nueva = new ConfiguracionAlarma(anterior.getId(), umbral, String.join(",", destinatarios),
					usuario, LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
			actual = configuracionDAO.save(nueva);
			log.info("Configuración de la alarma cambiada por {}: umbral {} °C, {} destinatario(s)",
					usuario != null ? usuario.getUsername() : "-", umbral, destinatarios.size());
			return actual;
		} catch (Exception e) {
			log.error(e.getMessage(), e);
			throw BusinessException.builder().ex(e).build();
		}
	}

	// Sin espacios, en minúsculas, sin vacíos ni repetidos (respeta el orden en que se cargaron)
	private List<String> normalizar(List<String> mails) {
		List<String> resultado = new ArrayList<>();
		for (String mail : mails) {
			String limpio = mail == null ? "" : mail.trim().toLowerCase(Locale.ROOT);
			if (!limpio.isEmpty() && !resultado.contains(limpio)) {
				resultado.add(limpio);
			}
		}
		return resultado;
	}
}
