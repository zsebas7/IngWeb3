package ar.com.gaslogix.mail;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import ar.com.gaslogix.business.IConfiguracionAlarmaBusiness;
import ar.com.gaslogix.business.event.AlarmaCreadaEvent;
import ar.com.gaslogix.config.AsyncConfig;
import ar.com.gaslogix.model.ConfiguracionAlarma;
import ar.com.gaslogix.model.dto.AlarmaResponse;
import lombok.extern.slf4j.Slf4j;

/**
 * Manda el mail de alarma de temperatura a los destinatarios de la configuración de la alarma (los edita el ADMIN).
 *
 * Escucha AlarmaCreadaEvent recién cuando la lectura se confirma (AFTER_COMMIT: si hubo rollback no se avisa una
 * alarma que no existe) y en otro hilo (@Async: la lectura responde sin esperar al SMTP). Cualquier error de envío
 * se captura y se loguea; la alarma ya quedó guardada y se ve en el sistema aunque el mail no salga.
 */
@Component
@Slf4j
public class MailAlarmas {

	private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

	// Sin host configurado Spring Boot puede no crear el JavaMailSender: se pide solo si hace falta
	@Autowired
	private ObjectProvider<JavaMailSender> mailSender;

	@Autowired
	private IConfiguracionAlarmaBusiness configuracionBusiness;

	@Value("${spring.mail.host:}")
	private String host;

	@Value("${spring.mail.username:}")
	private String remitente;

	@Async(AsyncConfig.EJECUTOR_MAIL)
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void enviar(AlarmaCreadaEvent evento) {
		AlarmaResponse alarma = evento.alarma();
		try {
			ConfiguracionAlarma configuracion = configuracionBusiness.load();
			List<String> para = configuracion.listaDestinatarios();
			if (para.isEmpty() || StringUtils.isBlank(host)) {
				log.warn("Mail de alarma desactivado (no hay destinatarios configurados o falta MAIL_HOST): no se avisa la alarma {}",
						alarma.id());
				return;
			}
			SimpleMailMessage mail = new SimpleMailMessage();
			if (StringUtils.isNotBlank(remitente)) {
				mail.setFrom(remitente);
			}
			mail.setTo(para.toArray(String[]::new));
			mail.setSubject("GasLogix · Alarma de temperatura en la orden " + alarma.numeroOrden());
			mail.setText(texto(alarma, configuracion.getUmbralTemperatura()));
			mailSender.getObject().send(mail);
			log.info("Mail de la alarma {} (orden {}) enviado a {} destinatario(s)", alarma.id(), alarma.numeroOrden(),
					para.size());
		} catch (Exception e) {
			// La lectura ya se guardó y respondió: un fallo del SMTP solo queda en el log
			log.error("No se pudo enviar el mail de la alarma {} (orden {}): {}", alarma.id(), alarma.numeroOrden(),
					e.getMessage(), e);
		}
	}

	private String texto(AlarmaResponse a, BigDecimal umbral) {
		return """
				Se registró una alarma de temperatura.

				Orden: %d
				Fecha: %s
				Temperatura: %s °C (umbral: %s °C)

				Valores del momento:
				- Masa acumulada: %s kg
				- Densidad: %s
				- Caudal: %s kg/h

				La alarma queda pendiente hasta que un operador la acepte. Mientras tanto no se envían más avisos de esta orden.
				""".formatted(a.numeroOrden(), a.fecha().format(FORMATO_FECHA), a.temperatura().toPlainString(),
				umbral.toPlainString(), a.masaAcumulada().toPlainString(), a.densidad().toPlainString(),
				a.caudal().toPlainString());
	}
}
