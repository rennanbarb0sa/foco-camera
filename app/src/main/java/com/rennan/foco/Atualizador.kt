package com.rennan.foco

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Versão publicada nos Releases do GitHub. */
data class VersaoNova(val nome: String, val build: Int, val notas: String, val urlApk: String)

/**
 * Atualização pelo próprio app: procura a versão mais nova nos Releases do repositório,
 * baixa o APK e abre o instalador do Android (você só confirma).
 */
object Atualizador {
    private const val API = "https://api.github.com/repos/rennanbarb0sa/foco-camera/releases/latest"

    suspend fun verificar(): VersaoNova? = withContext(Dispatchers.IO) {
        runCatching {
            val conexao = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            val json = JSONObject(conexao.inputStream.use { it.readBytes().decodeToString() })
            val tag = json.getString("tag_name")
            val partes = Regex("""v?([\d.]+)-build(\d+)""").find(tag) ?: return@runCatching null
            val build = partes.groupValues[2].toInt()
            if (build <= BuildConfig.VERSION_CODE) return@runCatching null

            val arquivos = json.getJSONArray("assets")
            var url: String? = null
            for (i in 0 until arquivos.length()) {
                val a = arquivos.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url")
            }
            VersaoNova(
                nome = partes.groupValues[1],
                build = build,
                notas = json.optString("body", "").trim(),
                urlApk = url ?: return@runCatching null,
            )
        }.onFailure { Registro.anotar("Falha ao procurar atualização: ${it.message}") }.getOrNull()
    }

    /** Baixa o APK para a pasta temporária do app. [progresso] vai de 0 a 1. */
    suspend fun baixar(ctx: Context, v: VersaoNova, progresso: (Float) -> Unit): File? = withContext(Dispatchers.IO) {
        runCatching {
            val pasta = File(ctx.cacheDir, "atualizacao").apply {
                mkdirs()
                listFiles()?.forEach { it.delete() }
            }
            val destino = File(pasta, "Foco-${v.nome}.apk")
            val conexao = (URL(v.urlApk).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 10000
                readTimeout = 20000
            }
            val total = conexao.contentLengthLong
            conexao.inputStream.use { entrada ->
                destino.outputStream().use { saida ->
                    val buffer = ByteArray(64 * 1024)
                    var lido = 0L
                    while (true) {
                        val n = entrada.read(buffer)
                        if (n < 0) break
                        saida.write(buffer, 0, n)
                        lido += n
                        if (total > 0) progresso(lido.toFloat() / total)
                    }
                }
            }
            destino
        }.onFailure { Registro.anotar("Falha ao baixar atualização: ${it.message}") }.getOrNull()
    }

    /** O Android exige que você permita, uma vez, que o Foco instale apps. */
    fun podeInstalar(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    fun pedirPermissao(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun instalar(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.arquivos", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
