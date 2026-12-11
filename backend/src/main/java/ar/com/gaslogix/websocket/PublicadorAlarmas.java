package ar.com.gaslogix.websocket;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import ar.com.gaslogix.business.event.AlarmaAceptadaEvent;
import ar.com.gaslogix.business.event.AlarmaCreadaEvent;
import ar.com.gaslogix.controllers.Constants;
import ar.com.gaslogix.model.dto.AlarmaResponse;
import lombok.extern.slf4j.Slf4j;

/**
 * Publica en /topic/alarmas cada alarma creada (estado PENDIENTE) o aceptada (ACEPTADA, con usuario, fecha y
 * observación), con el mismo JSON que GET /api/v1/alarmas. El front distingue una de otra por el estado. Igual que
 * PublicadorOrdenes: recién después del commit y sin afectar al request si falla el envío.
 */
@Component
@Slf4j
public class PublicadorAlarmas {

	@Autowired
	private SimpMessagingTemplate wSock;

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void alarmaCreada(AlarmaCreadaEvent evento) {
		publicar(evento.alarma());
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void alarmaAceptada(AlarmaAceptadaEvent evento) {
		publicar(evento.alarma());
	}

	private void publicar(AlarmaResponse alarma) {
		try {
			wSock.convertAndSend(Constants.TOPIC_ALARMAS, alarma);
		} catch (Exception e) {
			// Los datos ya están guardados: un fallo al avisar no tiene que afectar al request
			log.error(e.getMessage(), e);
		}
	}
}
