package com.bookos.player

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import com.bookos.player.datos.EstadoBiblioteca
import com.bookos.player.ui.AppBookOS
import com.bookos.player.ui.EstadoNavegacion
import com.bookos.player.ui.Interfaz
import com.bookos.player.ui.Pantalla
import com.bookos.player.R
import com.bookos.player.ui.vincular
import com.bookos.player.vinculo.Vinculo
import com.bookos.player.ui.Reproductor
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var reproductor: Reproductor
    private lateinit var ui: Interfaz
    private val navegacion: EstadoNavegacion by viewModels()

    private val permisoAudio =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    private val preferenciasPermisos by lazy { getSharedPreferences("permisos", MODE_PRIVATE) }
    private var permisoEnCurso = false
    private val trasRedLocal = mutableListOf<() -> Unit>()
    private val pedirPermisos = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { concedidos ->
        permisoEnCurso = false
        if (concedidos[permisoAudio] == true) app.biblioteca.cargar(conPermiso = true)
        if (Manifest.permission.ACCESS_LOCAL_NETWORK in concedidos) {
            val acciones = trasRedLocal.toList()
            trasRedLocal.clear()
            if (concedidos[Manifest.permission.ACCESS_LOCAL_NETWORK] == true) acciones.forEach { it() }
            else ui.avisar(getString(R.string.falta_permiso_red_local))
        }
        tramitarRedLocal()
    }

    /** Android 17 pide permiso para hablar con otros equipos de la red de casa: se pide al ir a usarla. */
    private fun conRedLocal(accion: () -> Unit) {
        if (Build.VERSION.SDK_INT < 37 || tiene(Manifest.permission.ACCESS_LOCAL_NETWORK)) {
            accion()
            return
        }
        trasRedLocal.add(accion)
        tramitarRedLocal()
    }

    private fun tramitarRedLocal() {
        // Android rechaza un segundo diálogo mientras el anterior sigue abierto.
        if (Build.VERSION.SDK_INT < 37 || permisoEnCurso || trasRedLocal.isEmpty()) return
        if (tiene(Manifest.permission.ACCESS_LOCAL_NETWORK)) {
            val acciones = trasRedLocal.toList()
            trasRedLocal.clear()
            acciones.forEach { it() }
        } else if (preferenciasPermisos.getBoolean("red_solicitada", false) &&
            !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK)
        ) {
            trasRedLocal.clear()
            abrirAjustesPermisos()
        } else {
            permisoEnCurso = true
            preferenciasPermisos.edit().putBoolean("red_solicitada", true).apply()
            pedirPermisos.launch(arrayOf(Manifest.permission.ACCESS_LOCAL_NETWORK))
        }
    }

    private fun abrirAjustesPermisos() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = app
        app.discord.preparar(this)
        reproductor = Reproductor(this)
        ui = Interfaz(app, reproductor, navegacion)
        ui.pedirPermiso = { solicitarPermisos() }
        ui.conRedLocal = ::conRedLocal

        val conPermiso = tienePermiso()
        app.biblioteca.cargar(conPermiso)
        if (!conPermiso || (Build.VERSION.SDK_INT >= 33 && !tiene(Manifest.permission.POST_NOTIFICATIONS))) {
            solicitarPermisos(desdeUsuario = false)
        }

        setContent { AppBookOS(ui) }
        if (savedInstanceState == null) atender(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        atender(intent)
    }

    override fun onStart() {
        super.onStart()
        if (app.estado.ajustes.value.buscarActualizaciones) app.actualizador.comprobarSiToca()
        reproductor.conectar()
        if (tienePermiso() && app.biblioteca.flujo.value is EstadoBiblioteca.SinPermiso) app.biblioteca.cargar(true)
    }

    override fun onResume() {
        super.onResume()
        app.actualizador.alReanudar(this)
    }

    override fun onPause() {
        app.actualizador.alPausar(this)
        super.onPause()
    }

    override fun onStop() {
        reproductor.desconectar()
        super.onStop()
    }

    private fun tiene(permiso: String) = ContextCompat.checkSelfPermission(this, permiso) == PackageManager.PERMISSION_GRANTED
    private fun tienePermiso() = tiene(permisoAudio)

    private fun solicitarPermisos(desdeUsuario: Boolean = true) {
        if (permisoEnCurso) return
        val solicitados = preferenciasPermisos.getBoolean("solicitados", false)
        if (!desdeUsuario && solicitados) return
        if (desdeUsuario && !tienePermiso() && solicitados && !shouldShowRequestPermissionRationale(permisoAudio)) {
            abrirAjustesPermisos()
            return
        }
        val permisos = buildList {
            if (!tienePermiso()) add(permisoAudio)
            if (Build.VERSION.SDK_INT >= 33 && !tiene(Manifest.permission.POST_NOTIFICATIONS)) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !tiene(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        if (permisos.isEmpty()) return
        permisoEnCurso = true
        preferenciasPermisos.edit().putBoolean("solicitados", true).apply()
        pedirPermisos.launch(permisos.toTypedArray())
    }

    /** La notificación abre el reproductor; un gestor de archivos manda el audio a reproducir. */
    private fun atender(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_ABRIR_DESCARGAS, false)) ui.ir(com.bookos.player.ui.Pantalla.DescargasYouTube)
        if (intent.getBooleanExtra(EXTRA_ABRIR_REPRODUCTOR, false)) ui.reproductorAbierto = true
        if (intent.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        // El QR del escritorio: la cámara del móvil lo abre como enlace.
        Vinculo.desdeEnlace(uri)?.let { (codigo, hosts, puerto) ->
            ui.ir(Pantalla.Ajustes)
            ui.vincular(codigo, hosts, puerto)
            return
        }
        lifecycleScope.launch {
            // Si es un audio que MediaStore conoce, se reproduce como parte de
            // la biblioteca (con carátula, estadísticas y favoritos).
            val deLaBiblioteca = if (uri.authority == MediaStore.AUTHORITY && tienePermiso()) {
                val bib = app.biblioteca.flujo.filterIsInstance<EstadoBiblioteca.Lista>().first()
                runCatching { ContentUris.parseId(uri) }.getOrNull()?.let { id -> bib.canciones.firstOrNull { it.id == id } }
            } else null
            if (deLaBiblioteca != null) reproductor.reproducir(listOf(deLaBiblioteca))
            else reproductor.reproducirItem(MediaItem.Builder().setMediaId(uri.toString()).setUri(uri).build())
            ui.reproductorAbierto = true
        }
    }

    companion object {
        const val EXTRA_ABRIR_DESCARGAS = "abrir_descargas"
        const val EXTRA_ABRIR_REPRODUCTOR = "abrir_reproductor"
    }
}
