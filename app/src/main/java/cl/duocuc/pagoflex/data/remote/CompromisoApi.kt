package cl.duocuc.pagoflex.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

interface CompromisoApi {

    @GET("api/compromisos")
    suspend fun listarTodos(): List<CompromisoDto>

    @POST("api/compromisos")
    suspend fun crear(@Body compromiso: CompromisoDto): CompromisoDto

    @PUT("api/compromisos/{id}")
    suspend fun actualizar(@Path("id") id: Long, @Body compromiso: CompromisoDto): CompromisoDto

    @PUT("api/compromisos/folio/{folio}/estado/{estado}")
    suspend fun actualizarEstadoPorFolio(@Path("folio") folio: String, @Path("estado") estado: String): CompromisoDto

    @GET("api/compromisos/usuario/{usuarioId}")
    suspend fun listarPorUsuario(@Path("usuarioId") usuarioId: Long): List<CompromisoDto>
}
