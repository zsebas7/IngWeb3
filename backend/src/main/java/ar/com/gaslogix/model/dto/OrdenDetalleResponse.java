package ar.com.gaslogix.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import ar.com.gaslogix.model.Camion;
import ar.com.gaslogix.model.Chofer;
import ar.com.gaslogix.model.Cisterna;
import ar.com.gaslogix.model.Cliente;
import ar.com.gaslogix.model.Orden;
import ar.com.gaslogix.model.Producto;

/**
 * Detalle de una orden: sus datos, las entidades asociadas, las fechas de cada evento, los últimos valores de la
 * carga y el historial de cambios de estado. No incluye la contraseña de activación (habilita la carga y esta
 * pantalla es de monitoreo) ni datos internos como fechaUltimoDetalle.
 */
public record OrdenDetalleResponse(Long numeroOrden, String codigoExterno, int estado, CamionDetalle camion,
		ChoferDetalle chofer, ClienteDetalle cliente, ProductoDetalle producto, BigDecimal preset, BigDecimal tara,
		BigDecimal pesajeFinal, LocalDateTime fechaCargaPrevista, LocalDateTime fechaRecepcion,
		LocalDateTime fechaPesajeInicial, LocalDateTime fechaInicioCarga, LocalDateTime fechaFinCarga,
		LocalDateTime fechaPesajeFinal, BigDecimal ultimaMasaAcumulada, BigDecimal ultimaDensidad,
		BigDecimal ultimaTemperatura, BigDecimal ultimoCaudal, LocalDateTime fechaUltimoDato,
		List<CambioEstadoResponse> historial) {

	public record CamionDetalle(String patente, String descripcion, String codigoExterno,
			List<CisternaDetalle> cisternas) {
	}

	public record CisternaDetalle(String nombre, BigDecimal capacidadLitros) {
	}

	public record ChoferDetalle(String nombre, String apellido, String documento, String codigoExterno) {
	}

	public record ClienteDetalle(String razonSocial, String contacto, String codigoExterno) {
	}

	public record ProductoDetalle(String nombre, String descripcion, String codigoExterno) {
	}

	/** Arma el DTO desde la entidad. Lee las cisternas (LAZY): se llama dentro de una transacción. */
	public static OrdenDetalleResponse desde(Orden o, List<CambioEstadoResponse> historial) {
		Camion camion = o.getCamion();
		Chofer chofer = o.getChofer();
		Cliente cliente = o.getCliente();
		Producto producto = o.getProducto();
		List<CisternaDetalle> cisternas = camion.getCisternas().stream()
				.map((Cisterna c) -> new CisternaDetalle(c.getNombre(), c.getCapacidadLitros()))
				.toList();
		return new OrdenDetalleResponse(o.getNumeroOrden(), o.getCodigoExterno(), o.getEstado(),
				new CamionDetalle(camion.getPatente(), camion.getDescripcion(), camion.getCodigoExterno(), cisternas),
				new ChoferDetalle(chofer.getNombre(), chofer.getApellido(), chofer.getDocumento(), chofer.getCodigoExterno()),
				new ClienteDetalle(cliente.getRazonSocial(), cliente.getContacto(), cliente.getCodigoExterno()),
				new ProductoDetalle(producto.getNombre(), producto.getDescripcion(), producto.getCodigoExterno()),
				o.getPreset(), o.getTara(), o.getPesajeFinal(), o.getFechaCargaPrevista(), o.getFechaRecepcion(),
				o.getFechaPesajeInicial(), o.getFechaInicioCarga(), o.getFechaFinCarga(), o.getFechaPesajeFinal(),
				o.getUltimaMasaAcumulada(), o.getUltimaDensidad(), o.getUltimaTemperatura(), o.getUltimoCaudal(),
				o.getFechaUltimoDato(), historial);
	}
}
