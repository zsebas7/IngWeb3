package ar.com.gaslogix.websocket;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import ar.com.gaslogix.controllers.Constants;
import lombok.extern.slf4j.Slf4j;

/**
 * Publica en /topic/ordenes cada orden actualizada. Escucha el evento recién cuando la transacción se confirma
 * (AFTER_COMMIT): si hubo rollback no se avisa nada, así el front nunca muestra datos que no quedaron guardados.
 */
@Component
@Slf4j
public class PublicadorOrdenes {

	@Autowired
	private SimpMessagingTemplate wSock;

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void publicar(OrdenActualizadaEvent evento) {
		try {
			wSock.convertAndSend(Constants.TOPIC_ORDENES, evento.orden());
		} catch (Exception e) {
			// Los datos ya están guardados: un fallo al avisar no tiene que afectar al request
			log.error(e.getMessage(), e);
		}
	}
}
