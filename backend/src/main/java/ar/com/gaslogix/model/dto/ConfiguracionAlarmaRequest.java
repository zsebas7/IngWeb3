package ar.com.gaslogix.model.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Body de PUT /configuracion/alarma: umbral en °C (hasta 2 decimales) y lista de mails (puede ir vacía).
 */
public record ConfiguracionAlarmaRequest(BigDecimal umbral, List<String> destinatarios) {
}
