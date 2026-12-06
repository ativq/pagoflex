package cl.duocuc.pagoflex.data.repository

import cl.duocuc.pagoflex.data.model.CompromisoUi
import cl.duocuc.pagoflex.data.model.PagoDetalle
import cl.duocuc.pagoflex.data.model.UsuarioSesion
import cl.duocuc.pagoflex.data.remote.CompromisoApi
import cl.duocuc.pagoflex.data.remote.CompromisoDto
import cl.duocuc.pagoflex.data.remote.PagoApi
import cl.duocuc.pagoflex.data.remote.PagoDto
import cl.duocuc.pagoflex.data.remote.RetrofitClient
import cl.duocuc.pagoflex.data.remote.UsuarioApi
import cl.duocuc.pagoflex.data.remote.aCompromisoUi
import cl.duocuc.pagoflex.data.remote.aPagoDetalle
import cl.duocuc.pagoflex.data.remote.aUsuarioDto
import cl.duocuc.pagoflex.data.remote.aUsuarioSesion

// =====================================================================
// Repositorio Remoto para PagoFlex conectado a pagoflex-microservicios
// =====================================================================
class PagoFlexRemoteRepository(
    private val usuarioApi: UsuarioApi = RetrofitClient.usuarioApi,
    private val compromisoApi: CompromisoApi = RetrofitClient.compromisoApi,
    private val pagoApi: PagoApi = RetrofitClient.pagoApi
) {

    // --- USUARIOS ---
    suspend fun listarUsuarios(): Result<List<UsuarioSesion>> {
        return try {
            val dtos = usuarioApi.listarTodos()
            Result.success(dtos.map { it.aUsuarioSesion() })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun crearUsuario(usuario: UsuarioSesion, password: String): Result<UsuarioSesion> {
        return try {
            val dto = usuario.aUsuarioDto(password)
            val creado = usuarioApi.crear(dto)
            Result.success(creado.aUsuarioSesion())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun obtenerUsuarioPorId(id: Long): Result<UsuarioSesion> {
        return try {
            val dto = usuarioApi.obtenerPorId(id)
            Result.success(dto.aUsuarioSesion())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- COMPROMISOS ---
    suspend fun listarCompromisos(): Result<List<CompromisoUi>> {
        return try {
            val dtos = compromisoApi.listarTodos()
            Result.success(dtos.map { it.aCompromisoUi() })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun crearCompromiso(compromiso: CompromisoUi): Result<CompromisoUi> {
        return try {
            val dto = CompromisoDto(
                usuarioId = compromiso.idUsuarioFinal.toLong(),
                empresaId = compromiso.idEmpresa.toLong(),
                concepto = compromiso.concepto,
                numeroCuota = compromiso.numeroCuota,
                totalCuotas = compromiso.totalCuotas,
                monto = compromiso.monto,
                fechaVencimiento = compromiso.fechaVencimiento,
                estado = compromiso.estado
            )
            val creado = compromisoApi.crear(dto)
            Result.success(creado.aCompromisoUi())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listarCompromisosPorUsuario(usuarioId: Long): Result<List<CompromisoUi>> {
        return try {
            val dtos = compromisoApi.listarPorUsuario(usuarioId)
            Result.success(dtos.map { it.aCompromisoUi() })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- PAGOS ---
    suspend fun listarPagos(): Result<List<PagoDetalle>> {
        return try {
            val dtos = pagoApi.listarTodos()
            Result.success(dtos.map { it.aPagoDetalle() })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun registrarPago(compromisoId: Long, monto: Int, canal: String, medioPago: String): Result<PagoDetalle> {
        return try {
            val dto = PagoDto(
                compromisoId = compromisoId,
                montoPagado = monto,
                canal = canal,
                medioPago = medioPago
            )
            val creado = pagoApi.crear(dto)
            Result.success(creado.aPagoDetalle())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
