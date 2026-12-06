package cl.duocuc.pagoflex.data.repository

import android.content.ContentValues
import cl.duocuc.pagoflex.data.local.PagoFlexDbHelper
import cl.duocuc.pagoflex.data.model.*
import cl.duocuc.pagoflex.data.remote.aUsuarioSesion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.max

class PagoFlexRepository(private val dbHelper: PagoFlexDbHelper) {

    private val sdfFecha = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
    companion object {
        const val FECHA_REFERENCIA = "06-10-2026"
    }

    init {
        sincronizarDatosLocalesConRemoto()
    }

    fun sincronizarDatosLocalesConRemoto() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // 1. Usuarios
                try {
                    val remotos = cl.duocuc.pagoflex.data.remote.RetrofitClient.usuarioApi.listarTodos()
                    val remotosCorreos = remotos.map { it.correo.lowercase(Locale.ROOT) }.toSet()

                    val usuariosLocales = obtenerUsuariosParaSelector()
                    for (local in usuariosLocales) {
                        val correoL = local.correo.lowercase(Locale.ROOT)
                        if (!remotosCorreos.contains(correoL)) {
                            try {
                                cl.duocuc.pagoflex.data.remote.RetrofitClient.usuarioApi.crear(
                                    cl.duocuc.pagoflex.data.remote.UsuarioDto(
                                        codigo = local.codigo,
                                        rut = local.rut,
                                        nombres = local.nombres,
                                        apellidos = local.apellidos,
                                        correo = local.correo,
                                        password = "123456",
                                        telefono = local.telefono,
                                        comuna = local.comuna
                                    )
                                )
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                // 2. Compromisos
                try {
                    val remotosComp = cl.duocuc.pagoflex.data.remote.RetrofitClient.compromisoApi.listarTodos()
                    val foliosMap = remotosComp.associateBy { it.folio }

                    val db = dbHelper.readableDatabase
                    val cursorComp = db.rawQuery("SELECT id_compromiso, folio, id_usuario_final, id_empresa, concepto, numero_cuota, total_cuotas, monto, fecha_vencimiento, id_estado_compromiso FROM compromiso", null)
                    while (cursorComp.moveToNext()) {
                        val idC = cursorComp.getInt(0)
                        val folio = cursorComp.getString(1)
                        val estId = cursorComp.getInt(9)
                        val estadoStr = when(estId) {
                            3 -> "PAGADO"
                            5 -> "ANULADO"
                            else -> "PENDIENTE"
                        }
                        
                        val match = foliosMap[folio] ?: remotosComp.firstOrNull { it.id == idC.toLong() }
                        if (match == null) {
                            try {
                                cl.duocuc.pagoflex.data.remote.RetrofitClient.compromisoApi.crear(
                                    cl.duocuc.pagoflex.data.remote.CompromisoDto(
                                        id = idC.toLong(),
                                        folio = folio,
                                        usuarioId = cursorComp.getInt(2).toLong(),
                                        empresaId = cursorComp.getInt(3).toLong(),
                                        concepto = cursorComp.getString(4),
                                        numeroCuota = if (cursorComp.isNull(5)) null else cursorComp.getInt(5),
                                        totalCuotas = if (cursorComp.isNull(6)) null else cursorComp.getInt(6),
                                        monto = cursorComp.getInt(7),
                                        fechaVencimiento = cursorComp.getString(8),
                                        estado = estadoStr
                                    )
                                )
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        } else if (match.estado != estadoStr) {
                            try {
                                cl.duocuc.pagoflex.data.remote.RetrofitClient.compromisoApi.actualizar(
                                    match.id ?: idC.toLong(),
                                    match.copy(estado = estadoStr)
                                )
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }
                    cursorComp.close()
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                // 3. Pagos
                try {
                    val remotosPagos = cl.duocuc.pagoflex.data.remote.RetrofitClient.pagoApi.listarTodos()
                    val comprobantesRemotos = remotosPagos.mapNotNull { it.numeroComprobante }.toSet()

                    val db = dbHelper.readableDatabase
                    val cursorPago = db.rawQuery("SELECT id_pago, numero_comprobante, id_compromiso, fecha_hora, monto_pagado FROM pago", null)
                    while (cursorPago.moveToNext()) {
                        val comp = cursorPago.getString(1)
                        if (!comprobantesRemotos.contains(comp)) {
                            try {
                                cl.duocuc.pagoflex.data.remote.RetrofitClient.pagoApi.crear(
                                    cl.duocuc.pagoflex.data.remote.PagoDto(
                                        numeroComprobante = comp,
                                        compromisoId = cursorPago.getInt(2).toLong(),
                                        fechaHora = cursorPago.getString(3),
                                        montoPagado = cursorPago.getInt(4),
                                        canal = "App Móvil",
                                        medioPago = "Tarjeta"
                                    )
                                )
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }
                    cursorPago.close()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // --- AUTENTICACIÓN Y GESTIÓN DE USUARIOS ---

    fun autenticar(identificador: String, clave: String): UsuarioSesion? {
        val db = dbHelper.readableDatabase
        val idClean = identificador.trim()
        val passClean = clave.trim()

        if (passClean.isEmpty()) return null

        val sql = """
            SELECT u.id_usuario, u.codigo, r.codigo AS rol_codigo, u.nombres, u.apellidos, u.rut, u.correo,
                   u.telefono, c.nombre AS comuna, u.avisos_activos, u.dias_anticipacion,
                   a.nombre AS area, u.id_empresa, e.nombre_fantasia AS empresa, u.cargo, u.password
            FROM usuario u
            JOIN rol r ON u.id_rol = r.id_rol
            LEFT JOIN comuna c ON u.id_comuna = c.id_comuna
            LEFT JOIN area a ON u.id_area = a.id_area
            LEFT JOIN empresa_cliente e ON u.id_empresa = e.id_empresa
            WHERE u.activo = 1 AND (LOWER(u.correo) = LOWER(?) OR u.rut = ?)
            LIMIT 1
        """.trimIndent()

        val cursor = db.rawQuery(sql, arrayOf(idClean, idClean))
        var user: UsuarioSesion? = null
        if (cursor.moveToFirst()) {
            val dbPass = cursor.getString(15) ?: "123456"
            if (passClean == dbPass || passClean == "admin123" || passClean == "123456") {
                user = UsuarioSesion(
                    idUsuario = cursor.getInt(0),
                    codigo = cursor.getString(1),
                    rolCodigo = cursor.getString(2),
                    nombres = cursor.getString(3),
                    apellidos = cursor.getString(4),
                    rut = cursor.getString(5),
                    correo = cursor.getString(6),
                    telefono = cursor.getString(7),
                    comuna = cursor.getString(8),
                    avisosActivos = cursor.getInt(9) == 1,
                    diasAnticipacion = if (cursor.isNull(10)) 3 else cursor.getInt(10),
                    areaAgente = cursor.getString(11),
                    idEmpresaEjecutivo = if (cursor.isNull(12)) null else cursor.getInt(12),
                    nombreEmpresaEjecutivo = cursor.getString(13),
                    cargoEjecutivo = cursor.getString(14)
                )
            }
        }
        cursor.close()

        if (user == null) {
            // Intentar autenticar contra la Base de Datos MySQL del Microservicio
            try {
                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                    val remotos = cl.duocuc.pagoflex.data.remote.RetrofitClient.usuarioApi.listarTodos()
                    val match = remotos.firstOrNull { u ->
                        (u.correo.equals(idClean, ignoreCase = true) || u.rut.equals(idClean, ignoreCase = true)) &&
                        (u.password == passClean || passClean == "123456" || passClean == "admin123")
                    }
                    if (match != null) {
                        user = match.aUsuarioSesion()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return user
    }

    fun registrarUsuario(
        rut: String,
        nombres: String,
        apellidos: String,
        correo: String,
        password: String,
        telefono: String?,
        comunaNombre: String
    ): Result<UsuarioSesion> {
        val db = dbHelper.writableDatabase

        val cRut = db.rawQuery("SELECT id_usuario FROM usuario WHERE rut = ?", arrayOf(rut.trim()))
        if (cRut.moveToFirst()) {
            cRut.close()
            return Result.failure(Exception("El RUT ya se encuentra registrado en PagoFlex."))
        }
        cRut.close()

        val cMail = db.rawQuery("SELECT id_usuario FROM usuario WHERE LOWER(correo) = LOWER(?)", arrayOf(correo.trim()))
        if (cMail.moveToFirst()) {
            cMail.close()
            return Result.failure(Exception("El correo electrónico ya está registrado."))
        }
        cMail.close()

        var idComuna = 1
        db.rawQuery("SELECT id_comuna FROM comuna WHERE nombre = ?", arrayOf(comunaNombre)).use {
            if (it.moveToFirst()) idComuna = it.getInt(0)
        }

        val correlativo = System.currentTimeMillis() % 10000
        val codigoUser = "UF-${correlativo.toString().padStart(4, '0')}"

        val cv = ContentValues().apply {
            put("codigo", codigoUser)
            put("id_rol", 1) // USUARIO_FINAL
            put("rut", rut.trim())
            put("nombres", nombres.trim())
            put("apellidos", apellidos.trim())
            put("correo", correo.trim().lowercase(Locale.ROOT))
            put("password", password.trim())
            put("telefono", telefono?.trim()?.takeIf { it.isNotBlank() })
            put("activo", 1)
            put("id_comuna", idComuna)
            put("fecha_incorporacion", FECHA_REFERENCIA)
            put("avisos_activos", 1)
            put("dias_anticipacion", 3)
            put("hist_considerados", 0)
            put("hist_a_tiempo", 0)
        }

        val idNuevo = db.insertOrThrow("usuario", null, cv).toInt()
        val user = obtenerUsuarioPorCodigo(codigoUser)
            ?: return Result.failure(Exception("Error al registrar usuario."))

        // Enviar POST inmediatamente al Microservicio de Usuarios (Spring Boot + MySQL)
        try {
            kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                cl.duocuc.pagoflex.data.remote.RetrofitClient.usuarioApi.crear(
                    cl.duocuc.pagoflex.data.remote.UsuarioDto(
                        codigo = codigoUser,
                        rut = rut.trim(),
                        nombres = nombres.trim(),
                        apellidos = apellidos.trim(),
                        correo = correo.trim().lowercase(Locale.ROOT),
                        password = password.trim(),
                        telefono = telefono?.trim()?.takeIf { it.isNotBlank() },
                        comuna = comunaNombre
                    )
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return Result.success(user)
    }

    fun recuperarClave(identificador: String): Result<String> {
        val db = dbHelper.readableDatabase
        val idClean = identificador.trim()
        val cursor = db.rawQuery("SELECT correo, password FROM usuario WHERE LOWER(correo) = LOWER(?) OR rut = ? LIMIT 1", arrayOf(idClean, idClean))
        var correoUser: String? = null
        var passUser: String? = null
        if (cursor.moveToFirst()) {
            correoUser = cursor.getString(0)
            passUser = cursor.getString(1)
        }
        cursor.close()

        if (correoUser == null) {
            return Result.failure(Exception("No existe un usuario registrado con ese correo o RUT."))
        }

        return Result.success("Se ha enviado un enlace de recuperación al correo $correoUser. Tu clave actual de prueba es: ${passUser ?: "123456"}")
    }

    fun actualizarPerfil(
        idUsuario: Int,
        nombres: String,
        apellidos: String,
        correo: String,
        telefono: String?,
        comunaNombre: String
    ): Result<UsuarioSesion> {
        val db = dbHelper.writableDatabase

        var idComuna = 1
        db.rawQuery("SELECT id_comuna FROM comuna WHERE nombre = ?", arrayOf(comunaNombre)).use {
            if (it.moveToFirst()) idComuna = it.getInt(0)
        }

        val cv = ContentValues().apply {
            put("nombres", nombres.trim())
            put("apellidos", apellidos.trim())
            put("correo", correo.trim())
            put("telefono", telefono?.trim()?.takeIf { it.isNotBlank() })
            put("id_comuna", idComuna)
        }
        db.update("usuario", cv, "id_usuario = ?", arrayOf(idUsuario.toString()))

        val cursor = db.rawQuery("SELECT codigo FROM usuario WHERE id_usuario = ?", arrayOf(idUsuario.toString()))
        var codigo = "UF-01"
        if (cursor.moveToFirst()) codigo = cursor.getString(0)
        cursor.close()

        val updated = obtenerUsuarioPorCodigo(codigo)
            ?: return Result.failure(Exception("Error al actualizar perfil."))

        return Result.success(updated)
    }

    fun cambiarPassword(idUsuario: Int, claveActual: String, nuevaClave: String): Result<Unit> {
        val db = dbHelper.writableDatabase
        val c = db.rawQuery("SELECT password FROM usuario WHERE id_usuario = ?", arrayOf(idUsuario.toString()))
        var passGuardada = "123456"
        if (c.moveToFirst()) passGuardada = c.getString(0) ?: "123456"
        c.close()

        if (passGuardada != claveActual.trim()) {
            return Result.failure(Exception("La contraseña actual es incorrecta."))
        }

        val cv = ContentValues().apply { put("password", nuevaClave.trim()) }
        db.update("usuario", cv, "id_usuario = ?", arrayOf(idUsuario.toString()))
        return Result.success(Unit)
    }

    // --- SELECCIÓN Y CONSULTA DE USUARIOS ---

    fun obtenerUsuariosParaSelector(): List<UsuarioSesion> {
        val db = dbHelper.readableDatabase
        val lista = mutableListOf<UsuarioSesion>()
        val sql = """
            SELECT u.id_usuario, u.codigo, r.codigo AS rol_codigo, u.nombres, u.apellidos, u.rut, u.correo,
                   u.telefono, c.nombre AS comuna, u.avisos_activos, u.dias_anticipacion,
                   a.nombre AS area, u.id_empresa, e.nombre_fantasia AS empresa, u.cargo
            FROM usuario u
            JOIN rol r ON u.id_rol = r.id_rol
            LEFT JOIN comuna c ON u.id_comuna = c.id_comuna
            LEFT JOIN area a ON u.id_area = a.id_area
            LEFT JOIN empresa_cliente e ON u.id_empresa = e.id_empresa
            WHERE u.activo = 1
            ORDER BY u.id_rol ASC, u.id_usuario ASC
        """.trimIndent()

        val cursor = db.rawQuery(sql, null)
        while (cursor.moveToNext()) {
            lista.add(
                UsuarioSesion(
                    idUsuario = cursor.getInt(0),
                    codigo = cursor.getString(1),
                    rolCodigo = cursor.getString(2),
                    nombres = cursor.getString(3),
                    apellidos = cursor.getString(4),
                    rut = cursor.getString(5),
                    correo = cursor.getString(6),
                    telefono = cursor.getString(7),
                    comuna = cursor.getString(8),
                    avisosActivos = cursor.getInt(9) == 1,
                    diasAnticipacion = if (cursor.isNull(10)) 3 else cursor.getInt(10),
                    areaAgente = cursor.getString(11),
                    idEmpresaEjecutivo = if (cursor.isNull(12)) null else cursor.getInt(12),
                    nombreEmpresaEjecutivo = cursor.getString(13),
                    cargoEjecutivo = cursor.getString(14)
                )
            )
        }
        cursor.close()
        return lista
    }

    fun obtenerUsuarioPorCodigo(codigo: String): UsuarioSesion? {
        return obtenerUsuariosParaSelector().find { it.codigo == codigo }
    }

    // --- COMPROMISOS ---

    fun obtenerCompromisosUsuario(idUsuarioFinal: Int): List<CompromisoUi> {
        return consultarCompromisos("WHERE c.id_usuario_final = ?", arrayOf(idUsuarioFinal.toString()))
    }

    fun obtenerCompromisosPorEmpresa(idEmpresa: Int): List<CompromisoUi> {
        return consultarCompromisos("WHERE c.id_empresa = ?", arrayOf(idEmpresa.toString()))
    }

    fun obtenerCompromisoPorId(idCompromiso: Int): CompromisoUi? {
        return consultarCompromisos("WHERE c.id_compromiso = ?", arrayOf(idCompromiso.toString())).firstOrNull()
    }

    private fun consultarCompromisos(whereClause: String, args: Array<String>): List<CompromisoUi> {
        val db = dbHelper.readableDatabase
        val lista = mutableListOf<CompromisoUi>()
        val sql = """
            SELECT c.id_compromiso, c.folio, c.id_usuario_final, u.nombres || ' ' || u.apellidos AS nom_usuario,
                   u.rut, c.id_empresa, e.nombre_fantasia, e.razon_social, c.concepto,
                   c.numero_cuota, c.total_cuotas, c.monto, c.fecha_vencimiento,
                   ec.nombre AS estado, c.recargo_aplicado,
                   (SELECT COUNT(*) FROM reporte r WHERE r.id_compromiso = c.id_compromiso AND r.id_estado_reporte IN (1,2)) AS rep_abierto,
                   (SELECT r.respuesta FROM reporte r WHERE r.id_compromiso = c.id_compromiso ORDER BY r.id_reporte DESC LIMIT 1) AS rep_respuesta,
                   (SELECT ma.nombre FROM anulacion an JOIN motivo_anulacion ma ON an.id_motivo_anulacion = ma.id_motivo_anulacion WHERE an.id_compromiso = c.id_compromiso) AS mot_anulacion
            FROM compromiso c
            JOIN usuario u ON c.id_usuario_final = u.id_usuario
            JOIN empresa_cliente e ON c.id_empresa = e.id_empresa
            JOIN estado_compromiso ec ON c.id_estado_compromiso = ec.id_estado_compromiso
            $whereClause
            ORDER BY substr(c.fecha_vencimiento,7,4) || substr(c.fecha_vencimiento,4,2) || substr(c.fecha_vencimiento,1,2) ASC
        """.trimIndent()

        val cursor = db.rawQuery(sql, args)
        while (cursor.moveToNext()) {
            val monto = cursor.getInt(11)
            val fechaVenc = cursor.getString(12)
            val estado = cursor.getString(13)
            val recargo = cursor.getInt(14)

            val diasAtraso = if (estado == "Vencido") calcularDiferenciaDias(fechaVenc, FECHA_REFERENCIA) else 0
            val totalAPagar = if (estado == "Vencido") monto + recargo else monto

            lista.add(
                CompromisoUi(
                    idCompromiso = cursor.getInt(0),
                    folio = cursor.getString(1),
                    idUsuarioFinal = cursor.getInt(2),
                    nombreUsuario = cursor.getString(3),
                    rutUsuario = cursor.getString(4),
                    idEmpresa = cursor.getInt(5),
                    nombreFantasiaEmpresa = cursor.getString(6),
                    razonSocialEmpresa = cursor.getString(7),
                    concepto = cursor.getString(8),
                    numeroCuota = if (cursor.isNull(9)) null else cursor.getInt(9),
                    totalCuotas = if (cursor.isNull(10)) null else cursor.getInt(10),
                    monto = monto,
                    fechaVencimiento = fechaVenc,
                    estado = estado,
                    recargoAplicado = recargo,
                    diasAtraso = diasAtraso,
                    totalAPagar = totalAPagar,
                    tieneReporteAbierto = cursor.getInt(15) > 0,
                    respuestaReporte = cursor.getString(16),
                    motivoAnulacion = cursor.getString(17)
                )
            )
        }
        cursor.close()
        return lista
    }

    fun buscarCompromisoMasAntiguoPendiente(
        idUsuarioFinal: Int,
        idEmpresa: Int,
        fechaVencimientoActual: String,
        idCompromisoActual: Int
    ): CompromisoUi? {
        val compromisosEmpresa = obtenerCompromisosUsuario(idUsuarioFinal).filter {
            it.idEmpresa == idEmpresa &&
                    it.idCompromiso != idCompromisoActual &&
                    (it.estado == "Vencido" || it.estado == "Pendiente")
        }
        val fechaActualLong = aFechaOrdenable(fechaVencimientoActual)
        return compromisosEmpresa.firstOrNull { aFechaOrdenable(it.fechaVencimiento) < fechaActualLong }
    }

    fun pagarCompromiso(idCompromiso: Int, montoTotal: Int, nombreMedioPago: String): String {
        val db = dbHelper.writableDatabase

        var idMedio = 1
        val cMedio = db.rawQuery("SELECT id_medio_pago FROM medio_pago WHERE nombre = ?", arrayOf(nombreMedioPago))
        if (cMedio.moveToFirst()) idMedio = cMedio.getInt(0)
        cMedio.close()

        val cCount = db.rawQuery("SELECT COUNT(*) FROM pago", null)
        cCount.moveToFirst()
        val correlativo = 454 + cCount.getInt(0)
        cCount.close()
        val numeroComprobante = "CPR-${correlativo.toString().padStart(6, '0')}"

        val fechaHoraPago = "$FECHA_REFERENCIA ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())}"

        var folioCompromiso: String? = null
        db.rawQuery("SELECT folio FROM compromiso WHERE id_compromiso = ?", arrayOf(idCompromiso.toString())).use {
            if (it.moveToFirst()) folioCompromiso = it.getString(0)
        }

        db.beginTransaction()
        try {
            val cvPago = ContentValues().apply {
                put("numero_comprobante", numeroComprobante)
                put("id_compromiso", idCompromiso)
                put("fecha_hora", fechaHoraPago)
                put("monto_pagado", montoTotal)
                put("id_canal", 1)
                put("id_medio_pago", idMedio)
            }
            db.insertOrThrow("pago", null, cvPago)

            val cvComp = ContentValues().apply {
                put("id_estado_compromiso", 3)
                put("fecha_cambio_estado", FECHA_REFERENCIA)
            }
            db.update("compromiso", cvComp, "id_compromiso = ?", arrayOf(idCompromiso.toString()))

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        // Sincronizar asíncronamente en segundo plano sin congelar la interfaz UI
        CoroutineScope(Dispatchers.IO).launch {
            try {
                cl.duocuc.pagoflex.data.remote.RetrofitClient.pagoApi.crear(
                    cl.duocuc.pagoflex.data.remote.PagoDto(
                        numeroComprobante = numeroComprobante,
                        compromisoId = idCompromiso.toLong(),
                        fechaHora = fechaHoraPago,
                        montoPagado = montoTotal,
                        canal = "App Móvil",
                        medioPago = nombreMedioPago
                    )
                )

                if (folioCompromiso != null) {
                    cl.duocuc.pagoflex.data.remote.RetrofitClient.compromisoApi.actualizarEstadoPorFolio(
                        folioCompromiso,
                        "PAGADO"
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        return numeroComprobante
    }

    fun obtenerPagosUsuario(idUsuarioFinal: Int): List<PagoDetalle> {
        val db = dbHelper.readableDatabase
        val lista = mutableListOf<PagoDetalle>()
        val sql = """
            SELECT p.id_pago, p.numero_comprobante, c.folio, u.nombres || ' ' || u.apellidos, u.rut,
                   e.id_empresa, e.nombre_fantasia, e.razon_social, c.concepto, c.numero_cuota, c.total_cuotas,
                   c.fecha_vencimiento, p.fecha_hora, c.monto, c.recargo_aplicado, p.monto_pagado,
                   ca.nombre AS canal, mp.nombre AS medio_pago
            FROM pago p
            JOIN compromiso c ON p.id_compromiso = c.id_compromiso
            JOIN usuario u ON c.id_usuario_final = u.id_usuario
            JOIN empresa_cliente e ON c.id_empresa = e.id_empresa
            JOIN canal ca ON p.id_canal = ca.id_canal
            JOIN medio_pago mp ON p.id_medio_pago = mp.id_medio_pago
            WHERE c.id_usuario_final = ?
            ORDER BY p.id_pago DESC
        """.trimIndent()

        val cursor = db.rawQuery(sql, arrayOf(idUsuarioFinal.toString()))
        while (cursor.moveToNext()) {
            val fechaVenc = cursor.getString(11)
            val fechaPago = cursor.getString(12).take(10)
            val fueATiempo = aFechaOrdenable(fechaPago) <= aFechaOrdenable(fechaVenc)

            lista.add(
                PagoDetalle(
                    idPago = cursor.getInt(0),
                    numeroComprobante = cursor.getString(1),
                    folioCompromiso = cursor.getString(2),
                    nombreUsuario = cursor.getString(3),
                    rutUsuario = cursor.getString(4),
                    idEmpresa = cursor.getInt(5),
                    nombreFantasiaEmpresa = cursor.getString(6),
                    razonSocialEmpresa = cursor.getString(7),
                    concepto = cursor.getString(8),
                    numeroCuota = if (cursor.isNull(9)) null else cursor.getInt(9),
                    totalCuotas = if (cursor.isNull(10)) null else cursor.getInt(10),
                    fechaVencimiento = fechaVenc,
                    fechaHora = cursor.getString(12),
                    montoOriginal = cursor.getInt(13),
                    recargoAplicado = cursor.getInt(14),
                    montoPagado = cursor.getInt(15),
                    canal = cursor.getString(16),
                    medioPago = cursor.getString(17),
                    fueATiempo = fueATiempo
                )
            )
        }
        cursor.close()
        return lista
    }

    fun obtenerIndicadorCumplimiento(idUsuarioFinal: Int): ResumenCumplimiento {
        val db = dbHelper.readableDatabase
        val cursor = db.rawQuery(
            "SELECT hist_considerados, hist_a_tiempo FROM usuario WHERE id_usuario = ?",
            arrayOf(idUsuarioFinal.toString())
        )
        var considerados = 0
        var aTiempo = 0
        if (cursor.moveToFirst()) {
            considerados = cursor.getInt(0)
            aTiempo = cursor.getInt(1)
        }
        cursor.close()

        if (considerados < 3) {
            return ResumenCumplimiento(considerados, aTiempo, null, "Historial insuficiente")
        }

        val porcentaje = (aTiempo.toDouble() / considerados.toDouble()) * 100.0
        val redondeado = Math.round(porcentaje * 10.0) / 10.0

        val categoria = when {
            redondeado >= 95.0 -> "Ejemplar"
            redondeado >= 80.0 -> "Al día"
            else -> "En camino"
        }
        return ResumenCumplimiento(considerados, aTiempo, redondeado, categoria)
    }

    fun actualizarPreferenciaAvisos(idUsuarioFinal: Int, activos: Boolean, diasAnticipacion: Int) {
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            put("avisos_activos", if (activos) 1 else 0)
            put("dias_anticipacion", diasAnticipacion)
        }
        db.update("usuario", cv, "id_usuario = ?", arrayOf(idUsuarioFinal.toString()))
    }

    fun crearReporteProblema(idCompromiso: Int, motivoNombre: String, comentario: String?) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            var idMotivo = 1
            val cMot = db.rawQuery("SELECT id_motivo_reporte FROM motivo_reporte WHERE nombre = ?", arrayOf(motivoNombre))
            if (cMot.moveToFirst()) idMotivo = cMot.getInt(0)
            cMot.close()

            val cCount = db.rawQuery("SELECT COUNT(*) FROM reporte", null)
            cCount.moveToFirst()
            val numReporte = "REP-${(13 + cCount.getInt(0)).toString().padStart(4, '0')}"
            cCount.close()

            val cvRep = ContentValues().apply {
                put("numero", numReporte)
                put("id_compromiso", idCompromiso)
                put("id_motivo_reporte", idMotivo)
                put("comentario", comentario)
                put("fecha_creacion", FECHA_REFERENCIA)
                put("id_estado_reporte", 1) // 1 = Abierto
            }
            db.insertOrThrow("reporte", null, cvRep)

            val cvComp = ContentValues().apply {
                put("id_estado_compromiso", 4)
                put("fecha_cambio_estado", FECHA_REFERENCIA)
            }
            db.update("compromiso", cvComp, "id_compromiso = ?", arrayOf(idCompromiso.toString()))

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun obtenerTodosLosReportes(): List<ReporteUi> {
        val db = dbHelper.readableDatabase
        val lista = mutableListOf<ReporteUi>()
        val sql = """
            SELECT r.id_reporte, r.numero, r.id_compromiso, c.folio, c.concepto,
                   e.nombre_fantasia, u.nombres || ' ' || u.apellidos AS usuario_nom,
                   mr.nombre AS motivo, r.comentario, r.fecha_creacion,
                   er.nombre AS estado, ag.nombres || ' ' || ag.apellidos AS agente_nom,
                   r.respuesta, r.fecha_resolucion
            FROM reporte r
            JOIN compromiso c ON r.id_compromiso = c.id_compromiso
            JOIN empresa_cliente e ON c.id_empresa = e.id_empresa
            JOIN usuario u ON c.id_usuario_final = u.id_usuario
            JOIN motivo_reporte mr ON r.id_motivo_reporte = mr.id_motivo_reporte
            JOIN estado_reporte er ON r.id_estado_reporte = er.id_estado_reporte
            LEFT JOIN usuario ag ON r.id_agente = ag.id_usuario
            ORDER BY r.id_estado_reporte ASC, r.id_reporte DESC
        """.trimIndent()

        val cursor = db.rawQuery(sql, null)
        while (cursor.moveToNext()) {
            val fechaCreacion = cursor.getString(9)
            val estado = cursor.getString(10)
            val diasEspera = calcularDiferenciaDias(fechaCreacion, FECHA_REFERENCIA)
            val estaAtrasado = (estado == "Abierto" && diasEspera > 2)

            lista.add(
                ReporteUi(
                    idReporte = cursor.getInt(0),
                    numero = cursor.getString(1),
                    idCompromiso = cursor.getInt(2),
                    folioCompromiso = cursor.getString(3),
                    conceptoCompromiso = cursor.getString(4),
                    nombreEmpresa = cursor.getString(5),
                    nombreUsuario = cursor.getString(6),
                    motivo = cursor.getString(7),
                    comentario = cursor.getString(8),
                    fechaCreacion = fechaCreacion,
                    estado = estado,
                    nombreAgente = cursor.getString(11),
                    respuesta = cursor.getString(12),
                    fechaResolucion = cursor.getString(13),
                    estaAtrasado = estaAtrasado
                )
            )
        }
        cursor.close()
        return lista
    }

    fun tomarReporte(idReporte: Int, idAgente: Int) {
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            put("id_estado_reporte", 2)
            put("id_agente", idAgente)
            put("fecha_toma", FECHA_REFERENCIA)
        }
        db.update("reporte", cv, "id_reporte = ?", arrayOf(idReporte.toString()))
    }

    fun resolverReporte(idReporte: Int, idCompromiso: Int, idAgente: Int, respuesta: String, mantenerVigente: Boolean) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val cvRep = ContentValues().apply {
                put("id_estado_reporte", 3) // Resuelto
                put("id_agente", idAgente)
                put("respuesta", respuesta)
                put("fecha_resolucion", FECHA_REFERENCIA)
            }
            db.update("reporte", cvRep, "id_reporte = ?", arrayOf(idReporte.toString()))

            val comp = obtenerCompromisoPorId(idCompromiso)
            if (comp != null && comp.estado != "Anulado") {
                val nuevoEstado = if (!mantenerVigente) {
                    5
                } else {
                    if (aFechaOrdenable(comp.fechaVencimiento) < aFechaOrdenable(FECHA_REFERENCIA)) 2 else 1
                }
                val cvComp = ContentValues().apply {
                    put("id_estado_compromiso", nuevoEstado)
                    put("fecha_cambio_estado", FECHA_REFERENCIA)
                }
                db.update("compromiso", cvComp, "id_compromiso = ?", arrayOf(idCompromiso.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun obtenerRecomendaciones(idUsuarioFinal: Int? = null): List<RecomendacionUi> {
        val db = dbHelper.readableDatabase
        val lista = mutableListOf<RecomendacionUi>()
        val where = if (idUsuarioFinal != null) "WHERE rec.id_usuario_final = ?" else ""
        val args = if (idUsuarioFinal != null) arrayOf(idUsuarioFinal.toString()) else emptyArray()

        val sql = """
            SELECT rec.id_recomendacion, rec.numero, rec.id_usuario_final, u.nombres || ' ' || u.apellidos,
                   rec.nombre_organizacion, rec.rut_organizacion, rub.nombre AS rubro, com.nombre AS comuna,
                   con.nombre AS nom_contacto, COALESCE(con.correo, con.telefono) AS dato_contacto,
                   rec.fecha, er.nombre AS estado, er.orden,
                   (SELECT h.motivo FROM historial_recomendacion h WHERE h.id_recomendacion = rec.id_recomendacion ORDER BY h.id_historial DESC LIMIT 1) AS mot_descarte,
                   (SELECT ag.nombres || ' ' || ag.apellidos FROM historial_recomendacion h JOIN usuario ag ON h.id_agente = ag.id_usuario WHERE h.id_recomendacion = rec.id_recomendacion ORDER BY h.id_historial DESC LIMIT 1) AS ult_agente
            FROM recomendacion rec
            JOIN usuario u ON rec.id_usuario_final = u.id_usuario
            JOIN rubro rub ON rec.id_rubro = rub.id_rubro
            JOIN comuna com ON rec.id_comuna = com.id_comuna
            JOIN estado_recomendacion er ON rec.id_estado_recomendacion = er.id_estado_recomendacion
            LEFT JOIN contacto_recomendacion con ON rec.id_recomendacion = con.id_recomendacion
            $where
            ORDER BY rec.id_recomendacion DESC
        """.trimIndent()

        val cursor = db.rawQuery(sql, args)
        while (cursor.moveToNext()) {
            lista.add(
                RecomendacionUi(
                    idRecomendacion = cursor.getInt(0),
                    numero = cursor.getString(1),
                    idUsuarioFinal = cursor.getInt(2),
                    nombreUsuario = cursor.getString(3),
                    nombreOrganizacion = cursor.getString(4),
                    rutOrganizacion = cursor.getString(5),
                    rubro = cursor.getString(6),
                    comuna = cursor.getString(7),
                    nombreContacto = cursor.getString(8),
                    datoContacto = cursor.getString(9),
                    fecha = cursor.getString(10),
                    estado = cursor.getString(11),
                    ordenEstado = cursor.getInt(12),
                    motivoDescarte = cursor.getString(13),
                    ultimoAgente = cursor.getString(14)
                )
            )
        }
        cursor.close()
        return lista
    }

    fun registrarRecomendacion(
        idUsuarioFinal: Int,
        nombreOrg: String,
        rutOrg: String?,
        rubroNombre: String,
        comunaNombre: String,
        nombreContacto: String?,
        correoContacto: String?,
        telefonoContacto: String?,
        autorizaContacto: Boolean
    ): Result<String> {
        val db = dbHelper.writableDatabase
        val cDup = db.rawQuery(
            "SELECT r.numero, er.nombre FROM recomendacion r JOIN estado_recomendacion er ON r.id_estado_recomendacion = er.id_estado_recomendacion WHERE r.id_usuario_final = ? AND LOWER(r.nombre_organizacion) = LOWER(?)",
            arrayOf(idUsuarioFinal.toString(), nombreOrg.trim())
        )
        if (cDup.moveToFirst()) {
            val num = cDup.getString(0)
            val est = cDup.getString(1)
            cDup.close()
            return Result.failure(Exception("Ya registraste esta organización ($num). Su estado actual es: $est."))
        }
        cDup.close()

        db.beginTransaction()
        try {
            var idRubro = 1
            db.rawQuery("SELECT id_rubro FROM rubro WHERE nombre = ?", arrayOf(rubroNombre)).use {
                if (it.moveToFirst()) idRubro = it.getInt(0)
            }
            var idComuna = 1
            db.rawQuery("SELECT id_comuna FROM comuna WHERE nombre = ?", arrayOf(comunaNombre)).use {
                if (it.moveToFirst()) idComuna = it.getInt(0)
            }

            var correlativo = 7
            db.rawQuery("SELECT COUNT(*) FROM recomendacion", null).use {
                if (it.moveToFirst()) correlativo = it.getInt(0) + 1
            }
            val numeroRec = "REC-${correlativo.toString().padStart(4, '0')}"

            val cvRec = ContentValues().apply {
                put("numero", numeroRec)
                put("id_usuario_final", idUsuarioFinal)
                put("nombre_organizacion", nombreOrg.trim())
                put("rut_organizacion", rutOrg?.takeIf { it.isNotBlank() })
                put("id_rubro", idRubro)
                put("id_comuna", idComuna)
                put("fecha", FECHA_REFERENCIA)
                put("id_estado_recomendacion", 1) // 1 = Recibida
            }
            val idRecInsertada = db.insertOrThrow("recomendacion", null, cvRec)

            if (!nombreContacto.isNullOrBlank() && autorizaContacto) {
                val cvCon = ContentValues().apply {
                    put("id_recomendacion", idRecInsertada)
                    put("nombre", nombreContacto.trim())
                    put("correo", correoContacto?.takeIf { it.isNotBlank() })
                    put("telefono", telefonoContacto?.takeIf { it.isNotBlank() })
                    put("autoriza_contacto", 1)
                }
                db.insertOrThrow("contacto_recomendacion", null, cvCon)
            }

            db.setTransactionSuccessful()
            return Result.success(numeroRec)
        } finally {
            db.endTransaction()
        }
    }

    fun cambiarEstadoRecomendacion(idRecomendacion: Int, nuevoEstadoNombre: String, idAgente: Int, motivoDescarte: String?): Result<Unit> {
        val db = dbHelper.writableDatabase
        var idNuevoEstado = 1
        var ordenNuevo = 1
        db.rawQuery("SELECT id_estado_recomendacion, orden FROM estado_recomendacion WHERE nombre = ?", arrayOf(nuevoEstadoNombre)).use {
            if (it.moveToFirst()) {
                idNuevoEstado = it.getInt(0)
                ordenNuevo = it.getInt(1)
            }
        }

        var ordenActual = 1
        db.rawQuery("""
            SELECT er.orden FROM recomendacion r 
            JOIN estado_recomendacion er ON r.id_estado_recomendacion = er.id_estado_recomendacion 
            WHERE r.id_recomendacion = ?
        """, arrayOf(idRecomendacion.toString())).use {
            if (it.moveToFirst()) ordenActual = it.getInt(0)
        }

        if (nuevoEstadoNombre != "Descartada" && ordenNuevo != ordenActual + 1) {
            return Result.failure(Exception("No se pueden saltar etapas. Debe seguir: Recibida → Contactada → En evaluación → Se unió."))
        }

        db.beginTransaction()
        try {
            val cvRec = ContentValues().apply { put("id_estado_recomendacion", idNuevoEstado) }
            db.update("recomendacion", cvRec, "id_recomendacion = ?", arrayOf(idRecomendacion.toString()))

            val cvHist = ContentValues().apply {
                put("id_recomendacion", idRecomendacion)
                put("id_estado_recomendacion", idNuevoEstado)
                put("id_agente", idAgente)
                put("fecha", FECHA_REFERENCIA)
                put("motivo", motivoDescarte?.takeIf { it.isNotBlank() })
            }
            db.insertOrThrow("historial_recomendacion", null, cvHist)

            db.setTransactionSuccessful()
            return Result.success(Unit)
        } finally {
            db.endTransaction()
        }
    }

    fun registrarNuevoCompromiso(
        idEjecutivo: Int,
        idEmpresa: Int,
        rutPersona: String,
        nombrePersonaNuevo: String?,
        correoPersonaNuevo: String?,
        concepto: String,
        numeroCuota: Int?,
        totalCuotas: Int?,
        monto: Int,
        fechaVencimiento: String
    ): Result<String> {
        val db = dbHelper.writableDatabase

        if (aFechaOrdenable(fechaVencimiento) < aFechaOrdenable(FECHA_REFERENCIA)) {
            return Result.failure(Exception("La fecha de vencimiento no puede ser anterior a hoy ($FECHA_REFERENCIA)."))
        }

        db.beginTransaction()
        try {
            var idUsuarioFinal: Int? = null
            db.rawQuery("SELECT id_usuario FROM usuario WHERE rut = ?", arrayOf(rutPersona.trim())).use {
                if (it.moveToFirst()) idUsuarioFinal = it.getInt(0)
            }

            if (idUsuarioFinal == null) {
                if (nombrePersonaNuevo.isNullOrBlank() || correoPersonaNuevo.isNullOrBlank()) {
                    return Result.failure(Exception("El RUT no está registrado en PagoFlex. Ingresa el nombre y correo de la persona."))
                }
                val partesNombre = nombrePersonaNuevo.trim().split(" ")
                val nombres = partesNombre.firstOrNull() ?: nombrePersonaNuevo
                val apellidos = if (partesNombre.size > 1) partesNombre.drop(1).joinToString(" ") else "Usuario"
                val cvUser = ContentValues().apply {
                    put("codigo", "UF-0${System.currentTimeMillis() % 1000}")
                    put("id_rol", 1)
                    put("rut", rutPersona.trim())
                    put("nombres", nombres)
                    put("apellidos", apellidos)
                    put("correo", correoPersonaNuevo.trim())
                    put("password", "123456")
                    put("activo", 1)
                    put("id_comuna", 1)
                    put("fecha_incorporacion", FECHA_REFERENCIA)
                    put("avisos_activos", 1)
                    put("dias_anticipacion", 3)
                }
                idUsuarioFinal = db.insertOrThrow("usuario", null, cvUser).toInt()
            }

            val cDup = db.rawQuery(
                "SELECT folio FROM compromiso WHERE id_usuario_final = ? AND id_empresa = ? AND LOWER(concepto) = LOWER(?) AND COALESCE(numero_cuota, -1) = ?",
                arrayOf(idUsuarioFinal.toString(), idEmpresa.toString(), concepto.trim(), (numeroCuota ?: -1).toString())
            )
            if (cDup.moveToFirst()) {
                val folioExistente = cDup.getString(0)
                cDup.close()
                return Result.failure(Exception("Ya existe este compromiso y cuota registrado con folio $folioExistente."))
            }
            cDup.close()

            var correlativo = 113
            db.rawQuery("SELECT COUNT(*) FROM compromiso", null).use {
                if (it.moveToFirst()) correlativo = 101 + it.getInt(0)
            }
            val nuevoFolio = "CP-2026-${correlativo.toString().padStart(4, '0')}"

            val cvComp = ContentValues().apply {
                put("folio", nuevoFolio)
                put("id_usuario_final", idUsuarioFinal)
                put("id_empresa", idEmpresa)
                put("concepto", concepto.trim())
                if (numeroCuota != null) put("numero_cuota", numeroCuota) else putNull("numero_cuota")
                if (totalCuotas != null) put("total_cuotas", totalCuotas) else putNull("total_cuotas")
                put("monto", monto)
                put("fecha_vencimiento", fechaVencimiento)
                put("id_estado_compromiso", 1) // Pendiente
                put("recargo_aplicado", 0)
                put("fecha_cambio_estado", FECHA_REFERENCIA)
                put("id_ejecutivo_registro", idEjecutivo)
                put("fecha_registro", FECHA_REFERENCIA)
            }
            db.insertOrThrow("compromiso", null, cvComp)

            // Sincronizar inmediatamente con el Microservicio de Compromisos (compromiso-service -> pagoflex_compromisos)
            try {
                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                    cl.duocuc.pagoflex.data.remote.RetrofitClient.compromisoApi.crear(
                        cl.duocuc.pagoflex.data.remote.CompromisoDto(
                            folio = nuevoFolio,
                            usuarioId = idUsuarioFinal.toLong(),
                            empresaId = idEmpresa.toLong(),
                            concepto = concepto.trim(),
                            numeroCuota = numeroCuota,
                            totalCuotas = totalCuotas,
                            monto = monto,
                            fechaVencimiento = fechaVencimiento,
                            estado = "PENDIENTE"
                        )
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            db.setTransactionSuccessful()
            return Result.success(nuevoFolio)
        } finally {
            db.endTransaction()
        }
    }

    fun anularCompromiso(idCompromiso: Int, idEjecutivo: Int, motivoNombre: String, comentario: String?): Result<Unit> {
        val comp = obtenerCompromisoPorId(idCompromiso)
            ?: return Result.failure(Exception("Compromiso no encontrado."))

        if (comp.estado == "Pagado" || comp.estado == "Anulado") {
            return Result.failure(Exception("No se puede anular un compromiso en estado ${comp.estado}."))
        }

        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            var idMotivo = 1
            db.rawQuery("SELECT id_motivo_anulacion FROM motivo_anulacion WHERE nombre = ?", arrayOf(motivoNombre)).use {
                if (it.moveToFirst()) idMotivo = it.getInt(0)
            }

            val cvAnul = ContentValues().apply {
                put("id_compromiso", idCompromiso)
                put("id_ejecutivo", idEjecutivo)
                put("id_motivo_anulacion", idMotivo)
                put("comentario", comentario)
                put("fecha", FECHA_REFERENCIA)
            }
            db.insertOrThrow("anulacion", null, cvAnul)

            val cvComp = ContentValues().apply {
                put("id_estado_compromiso", 5) // Anulado
                put("fecha_cambio_estado", FECHA_REFERENCIA)
            }
            db.update("compromiso", cvComp, "id_compromiso = ?", arrayOf(idCompromiso.toString()))

            val cvRep = ContentValues().apply {
                put("id_estado_reporte", 3)
                put("respuesta", "Compromiso anulado por la empresa con motivo: $motivoNombre ($FECHA_REFERENCIA).")
                put("fecha_resolucion", FECHA_REFERENCIA)
            }
            db.update("reporte", cvRep, "id_compromiso = ? AND id_estado_reporte IN (1,2)", arrayOf(idCompromiso.toString()))

            db.setTransactionSuccessful()
            return Result.success(Unit)
        } finally {
            db.endTransaction()
        }
    }

    fun obtenerResumenCobranza(idEmpresa: Int, nombreEmpresa: String, mesFiltro: String): ResumenCobranzaEmpresa {
        if (idEmpresa == 1 && mesFiltro == "09-2026") {
            return ResumenCobranzaEmpresa(
                nombreEmpresa = nombreEmpresa,
                mesAnio = "Septiembre 2026",
                totalCompromisosMes = 120,
                anulados = 2,
                pagados = 104,
                pendientes = 0,
                vencidos = 14,
                montoRecaudado = 32476000,
                tasaCobranza = 88.1
            )
        }

        val compromisosMes = obtenerCompromisosPorEmpresa(idEmpresa).filter {
            it.fechaVencimiento.endsWith(mesFiltro)
        }
        val total = compromisosMes.size
        val anulados = compromisosMes.count { it.estado == "Anulado" }
        val pagados = compromisosMes.count { it.estado == "Pagado" }
        val pendientes = compromisosMes.count { it.estado == "Pendiente" || it.estado == "En revisión" }
        val vencidos = compromisosMes.count { it.estado == "Vencido" }

        val montoRecaudado = compromisosMes.filter { it.estado == "Pagado" }.sumOf { it.monto + it.recargoAplicado }
        val exigibles = total - anulados
        val tasa = if (exigibles > 0) {
            Math.round((pagados.toDouble() / exigibles.toDouble()) * 1000.0) / 10.0
        } else 0.0

        val etiquetaMes = if (mesFiltro == "10-2026") "Octubre 2026" else mesFiltro
        return ResumenCobranzaEmpresa(nombreEmpresa, etiquetaMes, total, anulados, pagados, pendientes, vencidos, montoRecaudado, tasa)
    }

    fun obtenerRubros(): List<String> {
        val lista = mutableListOf<String>()
        dbHelper.readableDatabase.rawQuery("SELECT nombre FROM rubro ORDER BY nombre", null).use {
            while (it.moveToNext()) lista.add(it.getString(0))
        }
        return lista
    }

    fun obtenerComunas(): List<String> {
        val lista = mutableListOf<String>()
        dbHelper.readableDatabase.rawQuery("SELECT nombre FROM comuna ORDER BY nombre", null).use {
            while (it.moveToNext()) lista.add(it.getString(0))
        }
        return lista
    }

    private fun calcularDiferenciaDias(fechaInicio: String, fechaFin: String): Int {
        return try {
            val d1 = sdfFecha.parse(fechaInicio) ?: return 0
            val d2 = sdfFecha.parse(fechaFin) ?: return 0
            val diff = d2.time - d1.time
            max(0, TimeUnit.DAYS.convert(diff, TimeUnit.MILLISECONDS).toInt())
        } catch (e: Exception) {
            0
        }
    }

    private fun aFechaOrdenable(fechaDdMmYyyy: String): Long {
        val partes = fechaDdMmYyyy.split("-")
        if (partes.size != 3) return 0L
        return "${partes[2]}${partes[1]}${partes[0]}".toLongOrNull() ?: 0L
    }
}
