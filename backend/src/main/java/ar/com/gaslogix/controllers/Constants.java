package ar.com.gaslogix.controllers;

public final class Constants {

	private Constants() {
	}

	// Rutas de la API
	public static final String URL_API = "/api";
	public static final String URL_API_VERSION = "/v1";
	public static final String URL_BASE = URL_API + URL_API_VERSION;

	public static final String URL_LOGIN = URL_BASE + "/login";
	public static final String URL_ORDENES = URL_BASE + "/ordenes";
	public static final String URL_ALARMAS = URL_BASE + "/alarmas";
	public static final String URL_CONFIGURACION_ALARMA = URL_BASE + "/configuracion/alarma";

	// WebSocket (STOMP): endpoint de conexión y destinos donde se publican las órdenes actualizadas y las alarmas
	// creadas o aceptadas
	public static final String URL_WS = URL_BASE + "/ws";
	public static final String TOPIC_ORDENES = "/topic/ordenes";
	public static final String TOPIC_ALARMAS = "/topic/alarmas";

	// Estados de la orden
	public static final int ESTADO_PENDIENTE_PESAJE_INICIAL = 1;
	public static final int ESTADO_CON_PESAJE_INICIAL = 2;
	public static final int ESTADO_CERRADA_PARA_CARGA = 3;
	public static final int ESTADO_FINALIZADA = 4;
}
