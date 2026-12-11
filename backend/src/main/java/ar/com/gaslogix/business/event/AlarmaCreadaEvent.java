package ar.com.gaslogix.business.event;

import ar.com.gaslogix.model.dto.AlarmaResponse;

/**
 * Se creó una alarma de temperatura. Lleva la alarma ya armada dentro de la transacción, así quien la escuche (el
 * mail y el WebSocket) no vuelve a consultar la base. Los listeners deben usar
 * TransactionalEventListener(AFTER_COMMIT) para no avisar una alarma que después se deshace con un rollback.
 */
public record AlarmaCreadaEvent(AlarmaResponse alarma) {
}
