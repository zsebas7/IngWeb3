package ar.com.gaslogix.controllers;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ar.com.gaslogix.business.IAlarmaBusiness;
import ar.com.gaslogix.business.exception.BadRequestException;
import ar.com.gaslogix.business.exception.BusinessException;
import ar.com.gaslogix.business.exception.InvalidStateException;
import ar.com.gaslogix.business.exception.NotFoundException;
import ar.com.gaslogix.model.dto.AceptarAlarmaRequest;
import ar.com.gaslogix.model.dto.AlarmaResponse;
import ar.com.gaslogix.util.IStandartResponseBusiness;
import ar.com.gaslogix.util.StandartResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@Tag(name = "Alarmas", description = "Alarmas de temperatura de la carga: listado y aceptación")
public class AlarmaRestController extends BaseRestController {

	@Autowired
	private IAlarmaBusiness alarmaBusiness;

	@Autowired
	private IStandartResponseBusiness response;

	private static final String EJEMPLO_LISTADO = """
			{
			  "content": [
			    {
			      "id": 2,
			      "numeroOrden": 1001,
			      "temperatura": 52.4,
			      "masaAcumulada": 6100,
			      "densidad": 0.5431,
			      "caudal": 3150,
			      "fecha": "2026-12-15T08:25:10",
			      "estado": "PENDIENTE",
			      "usuarioAcepto": null,
			      "fechaAceptacion": null,
			      "observacion": null
			    },
			    {
			      "id": 1,
			      "numeroOrden": 1000,
			      "temperatura": 50.8,
			      "masaAcumulada": 4200,
			      "densidad": 0.5440,
			      "caudal": 3200,
			      "fecha": "2026-12-14T16:02:41",
			      "estado": "ACEPTADA",
			      "usuarioAcepto": "operador",
			      "fechaAceptacion": "2026-12-14T16:04:05",
			      "observacion": "Se revisó la cisterna, temperatura normalizada"
			    }
			  ],
			  "page": { "size": 20, "number": 0, "totalElements": 2, "totalPages": 1 }
			}""";

	private static final String EJEMPLO_ACEPTAR = """
			{
			  "observacion": "Se revisó la cisterna, temperatura normalizada"
			}""";

	@Operation(operationId = "listar-alarmas", summary = "Página de alarmas de temperatura, con filtros opcionales.",
			description = "Filtros (se combinan): estado (PENDIENTE o ACEPTADA) y parte del número de orden. Parámetros de "
					+ "página: page (desde 0), size (por defecto 20, máximo 100) y sort=campo,asc|desc. Se puede ordenar por "
					+ "fecha, temperatura, estado o fechaAceptacion; por defecto, fecha,desc. Siempre desempata por id "
					+ "(la más nueva primero).")
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Página de alarmas.", content = {
					@Content(mediaType = "application/json", examples = @ExampleObject(name = "Página de alarmas", value = EJEMPLO_LISTADO)) }),
			@ApiResponse(responseCode = "400", description = "Estado que no es PENDIENTE ni ACEPTADA, número de orden con algo que no sean dígitos o campo de ordenamiento no permitido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@GetMapping(value = Constants.URL_ALARMAS, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> listarAlarmas(
			@Parameter(description = "Filtra por estado: PENDIENTE o ACEPTADA. Sin valor, todas.") @RequestParam(required = false) String estado,
			@Parameter(description = "Parte del número de orden (solo dígitos): 1001 trae las de las órdenes que lo contienen.") @RequestParam(required = false) String numeroOrden,
			@ParameterObject @PageableDefault(size = 20, sort = "fecha", direction = Sort.Direction.DESC) Pageable pageable) {
		try {
			return new ResponseEntity<>(alarmaBusiness.listar(estado, numeroOrden, pageable), HttpStatus.OK);
		} catch (BadRequestException e) {
			return new ResponseEntity<>(response.build(HttpStatus.BAD_REQUEST, e, e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}

	@Operation(operationId = "aceptar-alarma", summary = "Acepta una alarma pendiente: registra el usuario logueado, la fecha y una observación opcional.",
			description = "Al aceptarla, la orden puede volver a disparar una alarma con la próxima lectura que supere el umbral. "
					+ "Se puede aceptar en cualquier estado de la orden: una alarma pendiente no bloquea el cierre. El body es opcional.",
			requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = false, content = @Content(mediaType = "application/json",
					examples = @ExampleObject(name = "Aceptación con observación", value = EJEMPLO_ACEPTAR))))
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Alarma aceptada.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = AlarmaResponse.class)) }),
			@ApiResponse(responseCode = "400", description = "La observación tiene más de 200 caracteres.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "404", description = "No existe una alarma con ese id.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "409", description = "La alarma ya fue aceptada.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@PostMapping(value = Constants.URL_ALARMAS + "/{id}/aceptar", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> aceptarAlarma(@Parameter(description = "Id de la alarma.") @PathVariable Long id,
			@RequestBody(required = false) AceptarAlarmaRequest body) {
		try {
			String observacion = body != null ? body.observacion() : null;
			return new ResponseEntity<>(alarmaBusiness.aceptar(id, observacion, getUserLogged()), HttpStatus.OK);
		} catch (BadRequestException e) {
			return new ResponseEntity<>(response.build(HttpStatus.BAD_REQUEST, e, e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (NotFoundException e) {
			return new ResponseEntity<>(response.build(HttpStatus.NOT_FOUND, e, e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (InvalidStateException e) {
			return new ResponseEntity<>(response.build(HttpStatus.CONFLICT, e, e.getMessage()), HttpStatus.CONFLICT);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}
}
