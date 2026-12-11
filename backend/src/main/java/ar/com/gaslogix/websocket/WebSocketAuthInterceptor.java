package ar.com.gaslogix.websocket;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

import com.auth0.jwt.exceptions.JWTVerificationException;

import ar.com.gaslogix.auth.IUsuarioBusiness;
import ar.com.gaslogix.auth.JwtService;
import ar.com.gaslogix.auth.Usuario;
import ar.com.gaslogix.auth.filters.JWTAuthorizationFilter;
import ar.com.gaslogix.business.exception.BusinessException;
import ar.com.gaslogix.business.exception.NotFoundException;

/**
 * Seguridad del WebSocket. El navegador no puede mandar el header Authorization al abrir el WebSocket, así que el
 * token viaja en el frame CONNECT de STOMP y se valida acá, con el mismo JwtService del filtro JWT.
 * Solo se conectan OPERADOR y ADMIN (INTEGRATION es el caudalímetro). Los clientes solo escuchan: no pueden publicar.
 */
@Component
public class WebSocketAuthInterceptor implements ChannelInterceptor {

	private static final List<String> ROLES_PERMITIDOS = List.of("ROLE_OPERADOR", "ROLE_ADMIN");

	@Autowired
	private JwtService jwtService;

	@Autowired
	private IUsuarioBusiness usuarioBusiness;

	@Override
	public Message<?> preSend(Message<?> message, MessageChannel channel) {
		StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
		if (accessor == null) {
			return message;
		}
		if (StompCommand.CONNECT.equals(accessor.getCommand())) {
			// Si el token no sirve se lanza la excepción: STOMP responde un frame ERROR y cierra la conexión
			accessor.setUser(autenticar(accessor.getFirstNativeHeader(HttpHeaders.AUTHORIZATION)));
		}
		if (StompCommand.SEND.equals(accessor.getCommand())) {
			// Sin esto, un cliente podría publicar datos falsos en /topic/ordenes
			throw new MessagingException("Los clientes no pueden publicar mensajes");
		}
		return message;
	}

	private UsernamePasswordAuthenticationToken autenticar(String header) {
		if (header == null || !header.startsWith(JWTAuthorizationFilter.TOKEN_PREFIX)) {
			throw new MessagingException("Falta el token");
		}
		Usuario usuario;
		try {
			String username = jwtService.validarToken(header.substring(JWTAuthorizationFilter.TOKEN_PREFIX.length()));
			usuario = usuarioBusiness.load(username);
		} catch (JWTVerificationException e) {
			throw new MessagingException("El token es inválido o venció");
		} catch (NotFoundException | BusinessException e) {
			throw new MessagingException("No se pudo validar el usuario del token");
		}
		if (!usuario.isEnabled() || !usuario.isAccountNonLocked()) {
			throw new MessagingException("El usuario del token está deshabilitado o bloqueado");
		}
		if (usuario.getRolesNombres().stream().noneMatch(ROLES_PERMITIDOS::contains)) {
			throw new MessagingException("El usuario no tiene permiso para el monitoreo en tiempo real");
		}
		return new UsernamePasswordAuthenticationToken(usuario, null, usuario.getAuthorities());
	}
}
