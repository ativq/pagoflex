package cl.duocuc.pagoflex.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface PagoApi {

    @GET("api/pagos")
    suspend fun listarTodos(): List<PagoDto>

    @POST("api/pagos")
    suspend fun crear(@Body pago: PagoDto): PagoDto

    @GET("api/pagos/compromiso/{compromisoId}")
    suspend fun obtenerPorCompromisoId(@Path("compromisoId") compromisoId: Long): PagoDto
}
