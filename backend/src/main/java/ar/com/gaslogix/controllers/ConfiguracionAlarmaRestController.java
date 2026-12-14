package ar.com.gaslogix.controllers;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import ar.com.gaslogix.business.IConfiguracionAlarmaBusiness;
import ar.com.gaslogix.business.exception.BadRequestException;
import ar.com.gaslogix.business.exception.BusinessException;
import ar.com.gaslogix.model.dto.ConfiguracionAlarmaRequest;
import ar.com.gaslogix.model.dto.ConfiguracionAlarmaResponse;
import ar.com.gaslogix.util.IStandartResponseBusiness;
import ar.com.gaslogix.util.StandartResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@Tag(name = "Configuración de la alarma", description = "Umbral de temperatura y destinatarios del mail de alarma")
public class ConfiguracionAlarmaRestController extends BaseRestController {

	@Autowired
	private IConfiguracionAlarmaBusiness configuracionBusiness;

	@Autowired
	private IStandartResponseBusiness response;

	private static final String EJEMPLO_CONFIGURACION = """
			{
			  "umbral": 50.00,
			  "destinatarios": ["planta@gaslogix.com.ar", "seguridad@gaslogix.com.ar"],
			  "usuarioModificacion": "admin",
			  "fechaModificacion": "2026-12-14T18:40:12"
			}""";

	private static final String EJEMPLO_PEDIDO = """
			{
			  "umbral": 48.5,
			  "destinatarios": ["planta@gaslogix.com.ar", "seguridad@gaslogix.com.ar"]
			}""";

	@Operation(operationId = "obtener-configuracion-alarma", summary = "Configuración actual de la alarma de temperatura.",
			description = "Umbral (°C) por encima del cual una lectura dispara la alarma y mails a los que se avisa. "
					+ "usuarioModificacion y fechaModificacion son null si nunca se cambió desde el sistema.")
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Configuración actual.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = ConfiguracionAlarmaResponse.class), examples = @ExampleObject(name = "Configuración", value = EJEMPLO_CONFIGURACION)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@GetMapping(value = Constants.URL_CONFIGURACION_ALARMA, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> obtenerConfiguracion() {
		try {
			return new ResponseEntity<>(ConfiguracionAlarmaResponse.desde(configuracionBusiness.load()), HttpStatus.OK);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}

	@Operation(operationId = "modificar-configuracion-alarma", summary = "Cambia el umbral y los destinatarios de la alarma (solo ADMIN).",
			description = "Registra el usuario logueado y la fecha. El cambio vale desde la lectura siguiente; las alarmas "
					+ "que ya estaban pendientes no cambian. Los mails se guardan en minúsculas y sin repetidos; la lista "
					+ "puede ir vacía (no se manda mail). El servidor de mail (SMTP) no se configura acá.",
			requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = "application/json",
					examples = @ExampleObject(name = "Nueva configuración", value = EJEMPLO_PEDIDO))))
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Configuración guardada.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = ConfiguracionAlarmaResponse.class), examples = @ExampleObject(name = "Configuración", value = EJEMPLO_CONFIGURACION)) }),
			@ApiResponse(responseCode = "400", description = "Falta el umbral, está fuera de -50 a 150 °C o tiene más de 2 decimales, hay más de 10 destinatarios o un mail no es válido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('ADMIN')")
	@PutMapping(value = Constants.URL_CONFIGURACION_ALARMA, consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> modificarConfiguracion(@RequestBody(required = false) ConfiguracionAlarmaRequest pedido) {
		try {
			return new ResponseEntity<>(
					ConfiguracionAlarmaResponse.desde(configuracionBusiness.update(pedido, getUserLogged())),
					HttpStatus.OK);
		} catch (BadRequestException e) {
			return new ResponseEntity<>(response.build(HttpStatus.BAD_REQUEST, e, e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}
}
