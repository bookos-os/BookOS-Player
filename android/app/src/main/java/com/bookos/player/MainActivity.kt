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
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import com.bookos.player.datos.EstadoBiblioteca
import com.bookos.player.ui.AppBookOS
import com.bookos.player.ui.Interfaz
import com.bookos.player.ui.Pantalla
import com.bookos.player.ui.vincular
import com.bookos.player.vinculo.Vinculo
import com.bookos.player.ui.Reproductor
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var reproductor: Reproductor
    private lateinit var ui: Interfaz

    private val permisoAudio =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    private val pedirPermisos = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { concedidos ->
        if (concedidos[permisoAudio] == true) app.biblioteca.cargar(conPermiso = true)
        // Denegado dos veces, Android ya no muestra el diálogo: el botón lleva a los ajustes de la app.
        else if (!shouldShowRequestPermissionRationale(permisoAudio)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = app
        reproductor = Reproductor(this)
        ui = Interfaz(app, reproductor)
        ui.pedirPermiso = ::solicitarPermisos

        val conPermiso = tienePermiso()
        app.biblioteca.cargar(conPermiso)
        if (!conPermiso || (Build.VERSION.SDK_INT >= 33 && !tiene(Manifest.permission.POST_NOTIFICATIONS))) {
            solicitarPermisos()
        }
        if (app.estado.ajustes.value.buscarActualizaciones) app.actualizador.comprobarSiToca()

        setContent { AppBookOS(ui) }
        if (savedInstanceState == null) atender(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        atender(intent)
    }

    override fun onStart() {
        super.onStart()
        reproductor.conectar()
        if (tienePermiso() && app.biblioteca.flujo.value is EstadoBiblioteca.SinPermiso) app.biblioteca.cargar(true)
    }

    override fun onStop() {
        reproductor.desconectar()
        super.onStop()
    }

    private fun tiene(permiso: String) = ContextCompat.checkSelfPermission(this, permiso) == PackageManager.PERMISSION_GRANTED
    private fun tienePermiso() = tiene(permisoAudio)

    private fun solicitarPermisos() {
        val permisos = buildList {
            add(permisoAudio)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            // Android 8 y 9: copiar canciones del ordenador a Música necesita
            // escribir; va en el mismo grupo que leer, así que es un solo diálogo.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        pedirPermisos.launch(permisos.toTypedArray())
    }

    /** La notificación abre el reproductor; un gestor de archivos manda el audio a reproducir. */
    private fun atender(intent: Intent) {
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
        const val EXTRA_ABRIR_REPRODUCTOR = "abrir_reproductor"
    }
}
