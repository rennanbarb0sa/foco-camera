package com.rennan.foco

import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Registro de erros guardado no próprio celular (nada sai do aparelho sem você enviar).
 * Serve para descobrir a causa exata de um problema em vez de adivinhar.
 */
object Registro {
    private var arquivo: File? = null
    private const val PREFS = "foco_registro"
    private val hora = SimpleDateFormat("dd/MM HH:mm:ss", Locale.US)

    fun iniciar(ctx: Context) {
        if (arquivo != null) return
        val app = ctx.applicationContext
        arquivo = File(app.filesDir, "registro.txt")
        val anterior = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                anotar("TRAVOU em ${t.name}: ${e.stackTraceToString().take(4000)}")
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("travou", true).commit()
            }
            anterior?.uncaughtException(t, e)
        }
        anotar("App aberto · v${BuildConfig.VERSION_NAME} · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
    }

    @Synchronized
    fun anotar(mensagem: String) {
        val f = arquivo ?: return
        runCatching {
            if (f.exists() && f.length() > 200_000) f.writeText(f.readText().takeLast(100_000))
            f.appendText("${hora.format(Date())} $mensagem\n")
        }
    }

    /** Mede quanto tempo um trabalho leva e anota no relatório (ex.: "Tempo · HDR: 2140 ms"). */
    inline fun <T> medir(nome: String, bloco: () -> T): T {
        val inicio = System.nanoTime()
        try {
            return bloco()
        } finally {
            anotar("Tempo · $nome: ${(System.nanoTime() - inicio) / 1_000_000} ms")
        }
    }

    /** true se o app fechou com erro na última vez (e limpa o aviso). */
    fun travouNaUltimaVez(ctx: Context): Boolean {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val travou = sp.getBoolean("travou", false)
        if (travou) sp.edit().putBoolean("travou", false).apply()
        return travou
    }

    fun enviar(ctx: Context) {
        val texto = runCatching { arquivo?.takeIf { it.exists() }?.readText()?.takeLast(30_000) }.getOrNull()
            ?: "Registro vazio"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Relatório do Foco v${BuildConfig.VERSION_NAME}")
            putExtra(Intent.EXTRA_TEXT, texto)
        }
        ctx.startActivity(Intent.createChooser(intent, "Enviar relatório"))
    }
}
