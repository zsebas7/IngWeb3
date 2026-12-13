package ar.com.gaslogix.controllers;

import java.time.LocalDate;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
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

import ar.com.gaslogix.business.IOrdenBusiness;
import ar.com.gaslogix.business.exception.BadPasswordException;
import ar.com.gaslogix.business.exception.BadRequestException;
import ar.com.gaslogix.business.exception.BusinessException;
import ar.com.gaslogix.business.exception.FoundException;
import ar.com.gaslogix.business.exception.InvalidStateException;
import ar.com.gaslogix.business.exception.NotFoundException;
import ar.com.gaslogix.model.Orden;
import ar.com.gaslogix.model.dto.CierreOrdenResponse;
import ar.com.gaslogix.model.dto.ConciliacionResponse;
import ar.com.gaslogix.model.dto.PesajeFinalRequest;
import ar.com.gaslogix.model.dto.PesajeInicialRequest;
import ar.com.gaslogix.model.dto.PesajeInicialResponse;
import ar.com.gaslogix.model.dto.ValidacionPasswordRequest;
import ar.com.gaslogix.model.dto.ValidacionPasswordResponse;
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
@Tag(name = "Órdenes", description = "Ciclo de vida de las órdenes de carga")
public class OrdenRestController extends BaseRestController {

	@Autowired
	private IOrdenBusiness ordenBusiness;

	@Autowired
	private IStandartResponseBusiness response;

	private static final String EJEMPLO_ORDEN = """
			{
			  "numeroOrden": 1001,
			  "codigoExterno": "SAP-ORD-1001",
			  "camion": {
			    "codigoExterno": "SAP-CAM-01",
			    "patente": "AB123CD",
			    "descripcion": "Scania",
			    "cisternas": [
			      { "nombre": "Cisterna 1", "capacidadLitros": 10000 },
			      { "nombre": "Cisterna 2", "capacidadLitros": 5000 }
			    ]
			  },
			  "chofer": { "codigoExterno": "SAP-CHO-01", "nombre": "Juan", "apellido": "Pérez", "documento": "30111222" },
			  "cliente": { "codigoExterno": "SAP-CLI-01", "razonSocial": "Refinor SRL", "contacto": "compras@refinor.com" },
			  "producto": { "codigoExterno": "SAP-PRO-01", "nombre": "Propano", "descripcion": "GLP propano" },
			  "fechaCargaPrevista": "2026-12-15T08:00:00",
			  "preset": 10000
			}""";

	private static final String EJEMPLO_RESUMEN = """
			[
			  { "estado": 1, "cantidad": 3 },
			  { "estado": 2, "cantidad": 1 },
			  { "estado": 3, "cantidad": 0 },
			  { "estado": 4, "cantidad": 12 }
			]""";

	private static final String EJEMPLO_LISTADO = """
			{
			  "content": [
			    {
			      "numeroOrden": 1001,
			      "estado": 2,
			      "patente": "AB123CD",
			      "preset": 10000,
			      "ultimaMasaAcumulada": 5500,
			      "ultimaTemperatura": 19.0,
			      "ultimaDensidad": 0.544,
			      "ultimoCaudal": 3200,
			      "fechaInicioCarga": "2026-12-15T08:10:00",
			      "fechaUltimoDato": "2026-12-15T08:15:30",
			      "fechaRecepcion": "2026-12-14T17:00:00",
			      "fechaCargaPrevista": "2026-12-15T08:00:00",
			      "alarmaPendiente": false
			    }
			  ],
			  "page": { "size": 20, "number": 0, "totalElements": 1, "totalPages": 1 }
			}""";

	private static final String EJEMPLO_DETALLE = """
			{
			  "numeroOrden": 1001,
			  "codigoExterno": "SAP-ORD-1001",
			  "estado": 2,
			  "camion": {
			    "patente": "AB123CD", "descripcion": "Scania", "codigoExterno": "SAP-CAM-01",
			    "cisternas": [ { "nombre": "Cisterna 1", "capacidadLitros": 10000 }, { "nombre": "Cisterna 2", "capacidadLitros": 5000 } ]
			  },
			  "chofer": { "nombre": "Juan", "apellido": "Pérez", "documento": "30111222", "codigoExterno": "SAP-CHO-01" },
			  "cliente": { "razonSocial": "Refinor SRL", "contacto": "compras@refinor.com", "codigoExterno": "SAP-CLI-01" },
			  "producto": { "nombre": "Propano", "descripcion": "GLP propano", "codigoExterno": "SAP-PRO-01" },
			  "preset": 10000,
			  "tara": 8500,
			  "pesajeFinal": null,
			  "fechaCargaPrevista": "2026-12-15T08:00:00",
			  "fechaRecepcion": "2026-12-14T17:00:00",
			  "fechaPesajeInicial": "2026-12-15T08:05:00",
			  "fechaInicioCarga": "2026-12-15T08:10:00",
			  "fechaFinCarga": "2026-12-15T08:15:30",
			  "fechaPesajeFinal": null,
			  "ultimaMasaAcumulada": 5500,
			  "ultimaDensidad": 0.544,
			  "ultimaTemperatura": 19.0,
			  "ultimoCaudal": 3200,
			  "fechaUltimoDato": "2026-12-15T08:15:30",
			  "historial": [
			    { "estadoAnterior": null, "estadoNuevo": 1, "fecha": "2026-12-14T17:00:00", "usuario": "operador", "observaciones": "Orden recibida desde SAP" },
			    { "estadoAnterior": 1, "estadoNuevo": 2, "fecha": "2026-12-15T08:05:00", "usuario": "operador", "observaciones": "Pesaje inicial registrado" }
			  ]
			}""";

	private static final String EJEMPLO_LECTURAS = """
			[
			  { "fecha": "2026-12-15T08:10:00", "masaAcumulada": 1000, "densidad": 0.54, "temperatura": 18.0, "caudal": 3000 },
			  { "fecha": "2026-12-15T08:10:10", "masaAcumulada": 1009, "densidad": 0.541, "temperatura": 18.1, "caudal": 3050 }
			]""";

	@Operation(operationId = "recibir-orden", summary = "Punto 1: recibe una orden de SAP y la deja en estado 1 (pendiente de pesaje inicial).",
			requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(mediaType = "application/json",
					examples = @ExampleObject(name = "Orden de SAP", value = EJEMPLO_ORDEN))))
	@ApiResponses(value = {
			@ApiResponse(responseCode = "201", description = "Orden creada. La URL de la orden va en el header Location."),
			@ApiResponse(responseCode = "400", description = "JSON inválido o faltan datos obligatorios.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "409", description = "Ya existe una orden con ese número o código externo, o la patente/documento recibido pertenece a otro camión/chofer.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@PostMapping(value = Constants.URL_ORDENES, consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> recibirOrden(HttpEntity<String> httpEntity) {
		try {
			// JSON crudo: lo convierte OrdenJsonDeserializer dentro del negocio
			Orden orden = ordenBusiness.recibirOrden(httpEntity.getBody(), getUserLogged());
			HttpHeaders responseHeaders = new HttpHeaders();
			responseHeaders.set("Location", Constants.URL_ORDENES + "/" + orden.getNumeroOrden());
			return new ResponseEntity<>(responseHeaders, HttpStatus.CREATED);
		} catch (BadRequestException e) {
			return new ResponseEntity<>(response.build(HttpStatus.BAD_REQUEST, e, e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (FoundException e) {
			return new ResponseEntity<>(response.build(HttpStatus.CONFLICT, e, e.getMessage()), HttpStatus.CONFLICT);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}

	@Operation(operationId = "pesaje-inicial", summary = "Punto 2: registra la tara, genera la contraseña de activación y pasa la orden a estado 2.")
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Pesaje registrado. Devuelve la contraseña de activación.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = PesajeInicialResponse.class)) }),
			@ApiResponse(responseCode = "400", description = "Falta la tara o no es mayor a 0.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "404", description = "No existe una orden con ese número.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "409", description = "La orden no está en estado 1.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@PostMapping(value = Constants.URL_ORDENES + "/{numeroOrden}/pesaje-inicial",
			consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> registrarPesajeInicial(@Parameter(description = "Número de orden de SAP.") @PathVariable Long numeroOrden,
			@RequestBody PesajeInicialRequest pesaje) {
		try {
			Orden orden = ordenBusiness.registrarPesajeInicial(numeroOrden, pesaje.tara(), getUserLogged());
			return new ResponseEntity<>(new PesajeInicialResponse(orden.getNumeroOrden(), orden.getTara(),
					orden.getFechaPesajeInicial(), orden.getPasswordActivacion()), HttpStatus.OK);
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

	@Operation(operationId = "validar-password", summary = "Punto 3.a: valida la contraseña de activación y devuelve el preset. Se puede repetir mientras la orden siga en estado 2.")
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Contraseña correcta. Devuelve el preset.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = ValidacionPasswordResponse.class)) }),
			@ApiResponse(responseCode = "400", description = "Falta la contraseña.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "401", description = "Contraseña incorrecta, o falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "404", description = "No existe una orden con ese número.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "409", description = "La orden no está en estado 2.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@PostMapping(value = Constants.URL_ORDENES + "/{numeroOrden}/validar-password",
			consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> validarPassword(@Parameter(description = "Número de orden de SAP.") @PathVariable Long numeroOrden,
			@RequestBody ValidacionPasswordRequest validacion) {
		try {
			Orden orden = ordenBusiness.validarPasswordActivacion(numeroOrden, validacion.password());
			return new ResponseEntity<>(new ValidacionPasswordResponse(orden.getPreset()), HttpStatus.OK);
		} catch (BadRequestException e) {
			return new ResponseEntity<>(response.build(HttpStatus.BAD_REQUEST, e, e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (BadPasswordException e) {
			return new ResponseEntity<>(response.build(HttpStatus.UNAUTHORIZED, e, e.getMessage()), HttpStatus.UNAUTHORIZED);
		} catch (NotFoundException e) {
			return new ResponseEntity<>(response.build(HttpStatus.NOT_FOUND, e, e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (InvalidStateException e) {
			return new ResponseEntity<>(response.build(HttpStatus.CONFLICT, e, e.getMessage()), HttpStatus.CONFLICT);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}

	@Operation(operationId = "cerrar-orden", summary = "Punto 4: cierra una orden en carga y la pasa a estado 3. Desde ese momento no acepta más lecturas.")
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Orden cerrada. Devuelve el estado nuevo y la última masa acumulada.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = CierreOrdenResponse.class)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "404", description = "No existe una orden con ese número.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "409", description = "La orden no está en estado 2 o todavía no recibió datos de carga.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@PostMapping(value = Constants.URL_ORDENES + "/{numeroOrden}/cierre", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> cerrarOrden(@Parameter(description = "Número de orden de SAP.") @PathVariable Long numeroOrden) {
		try {
			Orden orden = ordenBusiness.cerrarOrden(numeroOrden, getUserLogged());
			return new ResponseEntity<>(new CierreOrdenResponse(orden.getNumeroOrden(), orden.getEstado(),
					orden.getUltimaMasaAcumulada(), orden.getFechaFinCarga()), HttpStatus.OK);
		} catch (NotFoundException e) {
			return new ResponseEntity<>(response.build(HttpStatus.NOT_FOUND, e, e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (InvalidStateException e) {
			return new ResponseEntity<>(response.build(HttpStatus.CONFLICT, e, e.getMessage()), HttpStatus.CONFLICT);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}

	@Operation(operationId = "pesaje-final", summary = "Punto 5: registra el pesaje final de una orden cerrada, la pasa a estado 4 y devuelve la conciliación.")
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Pesaje registrado. Devuelve la conciliación.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = ConciliacionResponse.class)) }),
			@ApiResponse(responseCode = "400", description = "Falta el pesaje final, no es mayor a 0 o no es mayor a la tara.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "404", description = "No existe una orden con ese número.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "409", description = "La orden no está en estado 3.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@PostMapping(value = Constants.URL_ORDENES + "/{numeroOrden}/pesaje-final",
			consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> registrarPesajeFinal(@Parameter(description = "Número de orden de SAP.") @PathVariable Long numeroOrden,
			@RequestBody PesajeFinalRequest pesaje) {
		try {
			return new ResponseEntity<>(
					ordenBusiness.registrarPesajeFinal(numeroOrden, pesaje.pesajeFinal(), getUserLogged()), HttpStatus.OK);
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

	@Operation(operationId = "conciliacion", summary = "Punto 5: consulta la conciliación de una orden finalizada (estado 4).")
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Conciliación de la orden.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = ConciliacionResponse.class)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "404", description = "No existe una orden con ese número, o la orden no tiene conciliación registrada.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "409", description = "La orden no está en estado 4.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@GetMapping(value = Constants.URL_ORDENES + "/{numeroOrden}/conciliacion", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> obtenerConciliacion(@Parameter(description = "Número de orden de SAP.") @PathVariable Long numeroOrden) {
		try {
			return new ResponseEntity<>(ordenBusiness.obtenerConciliacion(numeroOrden), HttpStatus.OK);
		} catch (NotFoundException e) {
			return new ResponseEntity<>(response.build(HttpStatus.NOT_FOUND, e, e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (InvalidStateException e) {
			return new ResponseEntity<>(response.build(HttpStatus.CONFLICT, e, e.getMessage()), HttpStatus.CONFLICT);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}

	@Operation(operationId = "detalle-orden", summary = "Detalle de una orden: datos, entidades, fechas de cada evento, últimos valores e historial de estados.",
			description = "No incluye la contraseña de activación. El historial trae cada cambio de estado con su fecha y el usuario que lo hizo.")
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Detalle de la orden.", content = {
					@Content(mediaType = "application/json", examples = @ExampleObject(name = "Orden en carga", value = EJEMPLO_DETALLE)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "404", description = "No existe una orden con ese número.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@GetMapping(value = Constants.URL_ORDENES + "/{numeroOrden}", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> obtenerDetalle(@Parameter(description = "Número de orden de SAP.") @PathVariable Long numeroOrden) {
		try {
			return new ResponseEntity<>(ordenBusiness.obtenerDetalle(numeroOrden), HttpStatus.OK);
		} catch (NotFoundException e) {
			return new ResponseEntity<>(response.build(HttpStatus.NOT_FOUND, e, e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}

	@Operation(operationId = "lecturas-orden", summary = "Lecturas de la carga guardadas en detalle_carga, ordenadas por fecha (para los gráficos).",
			description = "Se guarda una lectura cada carga.detalle.frecuencia-segundos. Una orden sin lecturas devuelve una lista vacía.")
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Lecturas de la orden.", content = {
					@Content(mediaType = "application/json", examples = @ExampleObject(name = "Lecturas", value = EJEMPLO_LECTURAS)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "404", description = "No existe una orden con ese número.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@GetMapping(value = Constants.URL_ORDENES + "/{numeroOrden}/detalles", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> listarLecturas(@Parameter(description = "Número de orden de SAP.") @PathVariable Long numeroOrden) {
		try {
			return new ResponseEntity<>(ordenBusiness.listarLecturas(numeroOrden), HttpStatus.OK);
		} catch (NotFoundException e) {
			return new ResponseEntity<>(response.build(HttpStatus.NOT_FOUND, e, e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}

	@Operation(operationId = "listar-ordenes", summary = "Monitor: página de órdenes con los datos de la carga, con filtros opcionales.",
			description = "Filtros (se combinan): estado, parte del número de orden y rango de días de la carga prevista "
					+ "(desde y hasta incluidos, formato yyyy-MM-dd). Parámetros de página: page (desde 0), size (por defecto "
					+ "20, máximo 100) y sort=campo,asc|desc. Se puede ordenar por estado, numeroOrden, fechaRecepcion o "
					+ "fechaCargaPrevista; por defecto, fechaRecepcion,desc. Siempre desempata por numeroOrden ascendente.")
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Página de órdenes.", content = {
					@Content(mediaType = "application/json", examples = @ExampleObject(name = "Página de órdenes", value = EJEMPLO_LISTADO)) }),
			@ApiResponse(responseCode = "400", description = "Estado fuera de 1 a 4, número de orden con algo que no sean dígitos, fecha desde posterior a hasta, fecha con formato inválido o campo de ordenamiento no permitido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@GetMapping(value = Constants.URL_ORDENES, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> listarOrdenes(
			@Parameter(description = "Filtra por estado (1 a 4). Sin valor, todas.") @RequestParam(required = false) Integer estado,
			@Parameter(description = "Parte del número de orden (solo dígitos): 4189 trae las que lo contienen.") @RequestParam(required = false) String numeroOrden,
			@Parameter(description = "Carga prevista desde este día, incluido (yyyy-MM-dd).") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
			@Parameter(description = "Carga prevista hasta este día, incluido (yyyy-MM-dd).") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
			@ParameterObject @PageableDefault(size = 20, sort = "fechaRecepcion", direction = Sort.Direction.DESC) Pageable pageable) {
		try {
			return new ResponseEntity<>(ordenBusiness.listar(estado, numeroOrden, desde, hasta, pageable), HttpStatus.OK);
		} catch (BadRequestException e) {
			return new ResponseEntity<>(response.build(HttpStatus.BAD_REQUEST, e, e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}

	@Operation(operationId = "resumen-ordenes", summary = "Inicio: cantidad de órdenes en cada estado.",
			description = "Devuelve siempre los cuatro estados, de 1 a 4; un estado sin órdenes viene con cantidad 0.")
	@ApiResponses(value = {
			@ApiResponse(responseCode = "200", description = "Cantidad de órdenes por estado.", content = {
					@Content(mediaType = "application/json", examples = @ExampleObject(name = "Resumen", value = EJEMPLO_RESUMEN)) }),
			@ApiResponse(responseCode = "401", description = "Falta el token o es inválido.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "403", description = "El usuario no tiene rol OPERADOR ni ADMIN.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }),
			@ApiResponse(responseCode = "500", description = "Error interno.", content = {
					@Content(mediaType = "application/json", schema = @Schema(implementation = StandartResponse.class)) }) })
	@PreAuthorize("hasRole('OPERADOR') or hasRole('ADMIN')")
	@GetMapping(value = Constants.URL_ORDENES + "/resumen", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> resumenPorEstado() {
		try {
			return new ResponseEntity<>(ordenBusiness.resumenPorEstado(), HttpStatus.OK);
		} catch (BusinessException e) {
			return new ResponseEntity<>(response.build(HttpStatus.INTERNAL_SERVER_ERROR, e, e.getMessage()),
					HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}
}
