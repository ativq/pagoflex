package cl.duocuc.pagoflex.data.remote

import cl.duocuc.pagoflex.data.model.CompromisoUi
import cl.duocuc.pagoflex.data.model.PagoDetalle
import cl.duocuc.pagoflex.data.model.UsuarioSesion

data class UsuarioDto(
    val id: Long? = null,
    val codigo: String? = null,
    val rut: String? = null,
    val nombres: String,
    val apellidos: String,
    val correo: String,
    val password: String? = null,
    val telefono: String? = null,
    val comuna: String? = null
)

data class CompromisoDto(
    val id: Long? = null,
    val folio: String? = null,
    val usuarioId: Long,
    val empresaId: Long? = null,
    val concepto: String,
    val numeroCuota: Int? = null,
    val totalCuotas: Int? = null,
    val monto: Int,
    val fechaVencimiento: String,
    val estado: String
)

data class PagoDto(
    val id: Long? = null,
    val numeroComprobante: String? = null,
    val compromisoId: Long,
    val fechaHora: String? = null,
    val montoPagado: Int,
    val canal: String? = null,
    val medioPago: String? = null
)

fun UsuarioDto.aUsuarioSesion(): UsuarioSesion {
    val rol = when {
        codigo?.startsWith("AG") == true -> "AGENTE"
        codigo?.startsWith("EJ") == true -> "EJECUTIVO"
        else -> "USUARIO_FINAL"
    }
    return UsuarioSesion(
        idUsuario = (id ?: 0L).toInt(),
        codigo = codigo ?: "UF-${id ?: 0}",
        rolCodigo = rol,
        nombres = nombres,
        apellidos = apellidos,
        rut = rut ?: "12.345.678-9",
        correo = correo,
        telefono = telefono,
        comuna = comuna ?: "Maipú",
        avisosActivos = true,
        diasAnticipacion = 3,
        areaAgente = if (rol == "AGENTE") "Soporte" else null,
        idEmpresaEjecutivo = if (rol == "EJECUTIVO") 1 else null,
        nombreEmpresaEjecutivo = if (rol == "EJECUTIVO") "Inmobiliaria Altos del Maipo SpA" else null,
        cargoEjecutivo = if (rol == "EJECUTIVO") "Ejecutivo de Cobranza" else null
    )
}

fun UsuarioSesion.aUsuarioDto(passwordParam: String? = null): UsuarioDto {
    return UsuarioDto(
        id = if (idUsuario > 0) idUsuario.toLong() else null,
        codigo = codigo,
        rut = rut,
        nombres = nombres,
        apellidos = apellidos,
        correo = correo,
        password = passwordParam,
        telefono = telefono,
        comuna = comuna
    )
}

fun CompromisoDto.aCompromisoUi(): CompromisoUi {
    return CompromisoUi(
        idCompromiso = (id ?: 0L).toInt(),
        folio = folio ?: "FOL-${id ?: 0}",
        idUsuarioFinal = usuarioId.toInt(),
        nombreUsuario = "Usuario",
        rutUsuario = "12.345.678-9",
        idEmpresa = (empresaId ?: 1L).toInt(),
        nombreFantasiaEmpresa = "Empresa Cliente",
        razonSocialEmpresa = "Empresa S.A.",
        concepto = concepto,
        numeroCuota = numeroCuota,
        totalCuotas = totalCuotas,
        monto = monto,
        fechaVencimiento = fechaVencimiento,
        estado = estado,
        recargoAplicado = 0,
        diasAtraso = 0,
        totalAPagar = monto
    )
}

fun PagoDto.aPagoDetalle(): PagoDetalle {
    return PagoDetalle(
        idPago = (id ?: 0L).toInt(),
        numeroComprobante = numeroComprobante ?: "CMP-${id ?: 0}",
        folioCompromiso = "FOL-${compromisoId}",
        nombreUsuario = "Usuario",
        rutUsuario = "12.345.678-9",
        idEmpresa = 1,
        nombreFantasiaEmpresa = "Empresa Cliente",
        razonSocialEmpresa = "Empresa S.A.",
        concepto = "Pago de Servicio",
        numeroCuota = 1,
        totalCuotas = 1,
        fechaVencimiento = "",
        fechaHora = fechaHora ?: "",
        montoOriginal = montoPagado,
        recargoAplicado = 0,
        montoPagado = montoPagado,
        canal = canal ?: "App Móvil",
        medioPago = medioPago ?: "Tarjeta",
        fueATiempo = true
    )
}
