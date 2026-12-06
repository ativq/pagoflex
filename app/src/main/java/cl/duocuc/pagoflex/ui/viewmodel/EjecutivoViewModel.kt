package cl.duocuc.pagoflex.ui.viewmodel

import androidx.lifecycle.ViewModel
import cl.duocuc.pagoflex.data.local.SesionPreferencias
import cl.duocuc.pagoflex.data.model.CompromisoUi
import cl.duocuc.pagoflex.data.model.ResumenCobranzaEmpresa
import cl.duocuc.pagoflex.data.model.UsuarioSesion
import cl.duocuc.pagoflex.data.remote.aUsuarioSesion
import cl.duocuc.pagoflex.data.repository.PagoFlexRepository
import cl.duocuc.pagoflex.utils.Formatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class NuevoCompromisoFormState(
    val rutPersona: String = "", // Starts empty!
    val errorRut: String? = null,
    val concepto: String = "", // Starts empty!
    val errorConcepto: String? = null,
    val montoTexto: String = "", // Starts empty!
    val errorMonto: String? = null,
    val fechaVencimiento: String = "", // Starts empty!
    val errorFecha: String? = null,
    val esEnCuotas: Boolean = false,
    val numeroCuotaTexto: String = "",
    val totalCuotasTexto: String = "",
    val errorCuotas: String? = null,
    val nombreNuevoUsuario: String = "",
    val correoNuevoUsuario: String = "",
    val mensajeResultado: String? = null,
    val esErrorResultado: Boolean = false
)

data class EjecutivoUiState(
    val ejecutivoActivo: UsuarioSesion? = null,
    val compromisosEmpresa: List<CompromisoUi> = emptyList(),
    val mesSeleccionado: String = "10-2026",
    val filtroEstado: String = "Todos",
    val resumenCobranza: ResumenCobranzaEmpresa? = null,
    val listaUsuariosClientes: List<UsuarioSesion> = emptyList(),
    val motivoAnulacion: String = "Pagado directamente a la empresa",
    val comentarioAnulacion: String = "",
    val errorAnulacion: String? = null,
    val mensajeFeedback: String? = null
)

class EjecutivoViewModel(
    private val repository: PagoFlexRepository,
    private val preferencias: SesionPreferencias
) : ViewModel() {

    private val _uiState = MutableStateFlow(EjecutivoUiState())
    val uiState: StateFlow<EjecutivoUiState> = _uiState.asStateFlow()

    private val _formState = MutableStateFlow(NuevoCompromisoFormState())
    val formState: StateFlow<NuevoCompromisoFormState> = _formState.asStateFlow()

    init {
        cargarDatosEjecutivo()
    }

    fun cargarDatosEjecutivo() {
        val codigo = preferencias.obtenerCodigoUsuarioActivo()
        val ejecutivo = repository.obtenerUsuarioPorCodigo(codigo) ?: return
        val idEmpresa = ejecutivo.idEmpresaEjecutivo ?: 1
        val nombreEmpresa = ejecutivo.nombreEmpresaEjecutivo ?: "Altos del Maipo"

        val compromisos = repository.obtenerCompromisosPorEmpresa(idEmpresa)
        val resumen = repository.obtenerResumenCobranza(idEmpresa, nombreEmpresa, _uiState.value.mesSeleccionado)

        var usuariosClientes = repository.obtenerUsuariosParaSelector().filter {
            it.rolCodigo == "USUARIO_FINAL" || (!it.codigo.startsWith("AG") && !it.codigo.startsWith("EJ"))
        }

        try {
            kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                val remotos = cl.duocuc.pagoflex.data.remote.RetrofitClient.usuarioApi.listarTodos()
                val remotosConvertidos = remotos.map { it.aUsuarioSesion() }.filter {
                    it.rolCodigo == "USUARIO_FINAL" || (!it.codigo.startsWith("AG") && !it.codigo.startsWith("EJ"))
                }
                val rutsExistentes = usuariosClientes.map { it.rut }.toSet()
                val adicionales = remotosConvertidos.filter { !rutsExistentes.contains(it.rut) }
                usuariosClientes = usuariosClientes + adicionales
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        _uiState.update {
            it.copy(
                ejecutivoActivo = ejecutivo,
                compromisosEmpresa = compromisos,
                resumenCobranza = resumen,
                listaUsuariosClientes = usuariosClientes
            )
        }
    }

    fun cambiarMesResumen(mesAnio: String) {
        _uiState.update { it.copy(mesSeleccionado = mesAnio) }
        cargarDatosEjecutivo()
    }

    fun cambiarFiltroEstado(estado: String) {
        _uiState.update { it.copy(filtroEstado = estado) }
    }

    fun actualizarFormularioCompromiso(
        rut: String = _formState.value.rutPersona,
        concepto: String = _formState.value.concepto,
        monto: String = _formState.value.montoTexto,
        fecha: String = _formState.value.fechaVencimiento,
        esEnCuotas: Boolean = _formState.value.esEnCuotas,
        numCuota: String = _formState.value.numeroCuotaTexto,
        totCuotas: String = _formState.value.totalCuotasTexto,
        nomNuevo: String = _formState.value.nombreNuevoUsuario,
        correoNuevo: String = _formState.value.correoNuevoUsuario
    ) {
        val rutLimpio = rut.replace(".", "").replace("-", "")
        val rutFormateado = if (rutLimpio.length >= 8) Formatters.formatearRut(rut) else rut

        _formState.update {
            it.copy(
                rutPersona = rutFormateado, errorRut = null,
                concepto = concepto, errorConcepto = null,
                montoTexto = monto, errorMonto = null,
                fechaVencimiento = fecha, errorFecha = null,
                esEnCuotas = esEnCuotas,
                numeroCuotaTexto = numCuota, totalCuotasTexto = totCuotas, errorCuotas = null,
                nombreNuevoUsuario = nomNuevo, correoNuevoUsuario = correoNuevo,
                mensajeResultado = null
            )
        }
    }

    fun registrarCompromiso() {
        val f = _formState.value
        val ejecutivo = _uiState.value.ejecutivoActivo ?: return
        val idEmpresa = ejecutivo.idEmpresaEjecutivo ?: 1

        var errRut: String? = null
        var errConcepto: String? = null
        var errMonto: String? = null
        var errFecha: String? = null
        var errCuotas: String? = null
        var hayError = false

        if (!Formatters.validarRut(f.rutPersona)) {
            errRut = "RUT inválido. Verifica el número y dígito verificador."
            hayError = true
        }

        if (f.concepto.trim().length < 3) {
            errConcepto = "Ingresa un concepto descriptivo (mín. 3 caracteres)."
            hayError = true
        }

        val montoInt = f.montoTexto.toIntOrNull()
        if (montoInt == null || montoInt <= 0) {
            errMonto = "El monto debe ser un número entero en pesos mayor a $ 0."
            hayError = true
        }

        if (!f.fechaVencimiento.matches(Regex("^\\d{2}-\\d{2}-\\d{4}$"))) {
            errFecha = "Usa el formato DD-MM-AAAA (ej. 30-11-2026)."
            hayError = true
        }

        var nCuota: Int? = null
        var tCuotas: Int? = null
        if (f.esEnCuotas) {
            nCuota = f.numeroCuotaTexto.toIntOrNull()
            tCuotas = f.totalCuotasTexto.toIntOrNull()
            if (nCuota == null || tCuotas == null || nCuota <= 0 || nCuota > tCuotas) {
                errCuotas = "La cuota debe ser menor o igual al total de cuotas."
                hayError = true
            }
        }

        if (hayError) {
            _formState.update {
                it.copy(
                    errorRut = errRut,
                    errorConcepto = errConcepto,
                    errorMonto = errMonto,
                    errorFecha = errFecha,
                    errorCuotas = errCuotas
                )
            }
            return
        }

        val resultado = repository.registrarNuevoCompromiso(
            idEjecutivo = ejecutivo.idUsuario,
            idEmpresa = idEmpresa,
            rutPersona = f.rutPersona,
            nombrePersonaNuevo = f.nombreNuevoUsuario,
            correoPersonaNuevo = f.correoNuevoUsuario,
            concepto = f.concepto,
            numeroCuota = nCuota,
            totalCuotas = tCuotas,
            monto = montoInt!!,
            fechaVencimiento = f.fechaVencimiento
        )

        resultado.fold(
            onSuccess = { folio ->
                _formState.value = NuevoCompromisoFormState(
                    mensajeResultado = "¡Compromiso registrado en estado Pendiente con folio $folio!",
                    esErrorResultado = false
                )
                cargarDatosEjecutivo()
            },
            onFailure = { error ->
                _formState.update {
                    it.copy(mensajeResultado = error.message, esErrorResultado = true)
                }
            }
        )
    }

    fun actualizarDatosAnulacion(motivo: String, comentario: String) {
        _uiState.update { it.copy(motivoAnulacion = motivo, comentarioAnulacion = comentario, errorAnulacion = null) }
    }

    fun anularCompromiso(idCompromiso: Int, onSuccess: () -> Unit) {
        val state = _uiState.value
        val ejecutivo = state.ejecutivoActivo ?: return

        if (state.motivoAnulacion == "Otro" && state.comentarioAnulacion.trim().length < 5) {
            _uiState.update { it.copy(errorAnulacion = "Para el motivo 'Otro' debes ingresar un comentario explicativo.") }
            return
        }

        val resultado = repository.anularCompromiso(
            idCompromiso = idCompromiso,
            idEjecutivo = ejecutivo.idUsuario,
            motivoNombre = state.motivoAnulacion,
            comentario = state.comentarioAnulacion.trim()
        )

        resultado.fold(
            onSuccess = {
                _uiState.update { it.copy(comentarioAnulacion = "", errorAnulacion = null, mensajeFeedback = "Compromiso anulado correctamente.") }
                cargarDatosEjecutivo()
                onSuccess()
            },
            onFailure = { err ->
                _uiState.update { it.copy(errorAnulacion = err.message) }
            }
        )
    }

    fun limpiarFeedback() {
        _uiState.update { it.copy(mensajeFeedback = null, errorAnulacion = null) }
    }
}
