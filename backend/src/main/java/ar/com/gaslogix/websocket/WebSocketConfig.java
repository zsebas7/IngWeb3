package ar.com.gaslogix.websocket;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import ar.com.gaslogix.controllers.Constants;

/**
 * WebSocket con STOMP para el monitoreo en tiempo real. El front se conecta a /api/v1/ws y se suscribe a
 * /topic/ordenes; el backend publica ahí cada orden que recibe una lectura o cambia de estado.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

	@Autowired
	private WebSocketAuthInterceptor authInterceptor;

	@Override
	public void configureMessageBroker(MessageBrokerRegistry config) {
		// Broker en memoria: reparte a los suscriptores lo que se publica en /topic/...
		config.enableSimpleBroker("/topic");
	}

	@Override
	public void registerStompEndpoints(StompEndpointRegistry registry) {
		// Punto de conexión físico. Front y API salen por el mismo nginx, así que alcanza con el chequeo de origen
		// por defecto (mismo origen)
		registry.addEndpoint(Constants.URL_WS);
	}

	@Override
	public void configureClientInboundChannel(ChannelRegistration registration) {
		// Todo frame que manda el cliente (CONNECT, SUBSCRIBE, SEND...) pasa por el interceptor
		registration.interceptors(authInterceptor);
	}
}
