package ar.com.gaslogix.model.dto;

/**
 * Body de POST /alarmas/{id}/aceptar. La observación es opcional (hasta 200 caracteres).
 */
public record AceptarAlarmaRequest(String observacion) {
}
