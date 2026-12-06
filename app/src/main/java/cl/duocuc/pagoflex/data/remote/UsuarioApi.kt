package cl.duocuc.pagoflex.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface UsuarioApi {

    @GET("api/usuarios")
    suspend fun listarTodos(): List<UsuarioDto>

    @GET("api/usuarios/{id}")
    suspend fun obtenerPorId(@Path("id") id: Long): UsuarioDto

    @POST("api/usuarios")
    suspend fun crear(@Body usuario: UsuarioDto): UsuarioDto
}
