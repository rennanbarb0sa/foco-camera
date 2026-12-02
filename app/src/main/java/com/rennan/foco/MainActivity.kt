package com.rennan.foco

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.rennan.foco.camera.TelaCamera
import com.rennan.foco.editor.TelaEditor
import com.rennan.foco.galeria.TelaGaleria

sealed interface Tela {
    data object Camera : Tela
    data class Galeria(val foco: Uri?) : Tela
    data class Editor(val uri: Uri, val automatico: Boolean) : Tela
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color.White,
                    onPrimary = Color.Black,
                    background = Color.Black,
                    surface = Color(0xFF1C1C1E),
                ),
            ) {
                var tela by remember { mutableStateOf<Tela>(Tela.Camera) }
                when (val t = tela) {
                    Tela.Camera -> TelaCamera(abrirGaleria = { tela = Tela.Galeria(it) })

                    is Tela.Galeria -> {
                        BackHandler { tela = Tela.Camera }
                        TelaGaleria(
                            foco = t.foco,
                            voltar = { tela = Tela.Camera },
                            editar = { uri, auto -> tela = Tela.Editor(uri, auto) },
                        )
                    }

                    is Tela.Editor -> {
                        BackHandler { tela = Tela.Galeria(t.uri) }
                        TelaEditor(
                            uri = t.uri,
                            automatico = t.automatico,
                            fechar = { salva -> tela = Tela.Galeria(salva ?: t.uri) },
                        )
                    }
                }
            }
        }
    }
}
