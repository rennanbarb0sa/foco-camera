package com.rennan.foco

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Trabalho pesado depois do clique (HDR, efeitos) em segundo plano, um de cada vez,
 * para a câmera ficar livre na hora e a memória não estourar com várias fotos juntas.
 * Continua mesmo se você sair da tela da câmera.
 */
object Tarefas {
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val fila = Mutex()

    fun executar(nome: String, bloco: suspend () -> Unit) {
        escopo.launch {
            fila.withLock {
                runCatching { bloco() }.onFailure { Registro.anotar("Tarefa '$nome' falhou: ${it.stackTraceToString().take(1500)}") }
            }
        }
    }
}
