package cl.duocuc.pagoflex.data.remote

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
object RetrofitClient {
    
    var ipServidor: String = "192.168.1.2"
    var puertoGateway: Int = 8080

    val baseUrl: String
        get() = "http://$ipServidor:$puertoGateway/"

    private fun crearRetrofit(url: String): Retrofit {
        return Retrofit.Builder()
            .baseUrl(url)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    val usuarioApi: UsuarioApi
        get() = crearRetrofit(baseUrl).create(UsuarioApi::class.java)

    val compromisoApi: CompromisoApi
        get() = crearRetrofit(baseUrl).create(CompromisoApi::class.java)

    val pagoApi: PagoApi
        get() = crearRetrofit(baseUrl).create(PagoApi::class.java)
}
