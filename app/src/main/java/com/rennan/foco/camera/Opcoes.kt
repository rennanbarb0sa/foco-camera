package com.rennan.foco.camera

import android.content.Context
import kotlinx.coroutines.flow.MutableSharedFlow

/** Configurações da câmera, salvas no aparelho. */
data class Opcoes(
    val palma: Boolean = false,
    val sorriso: Boolean = false,
    val teclas: Boolean = true,
    val timer: Int = 0,
    val grade: Boolean = true,
    val hdr: Boolean = true,
    val videoQualidade: String = "UHD_30",
    val guiasRedes: Boolean = false,
    val cinema180: Boolean = true,
    val timelapseMs: Long = 1000L,
) {
    fun salvar(ctx: Context) {
        ctx.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE).edit()
            .putBoolean("palma", palma)
            .putBoolean("sorriso", sorriso)
            .putBoolean("teclas", teclas)
            .putInt("timer", timer)
            .putBoolean("grade", grade)
            .putBoolean("hdr", hdr)
            .putString("videoQualidade", videoQualidade)
            .putBoolean("guiasRedes", guiasRedes)
            .putBoolean("cinema180", cinema180)
            .putLong("timelapseMs", timelapseMs)
            .apply()
    }

    companion object {
        private const val ARQUIVO = "foco_opcoes"

        fun carregar(ctx: Context): Opcoes {
            val sp = ctx.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE)
            return Opcoes(
                palma = sp.getBoolean("palma", false),
                sorriso = sp.getBoolean("sorriso", false),
                teclas = sp.getBoolean("teclas", true),
                timer = sp.getInt("timer", 0),
                grade = sp.getBoolean("grade", true),
                hdr = sp.getBoolean("hdr", true),
                videoQualidade = sp.getString("videoQualidade", "UHD_30") ?: "UHD_30",
                guiasRedes = sp.getBoolean("guiasRedes", false),
                cinema180 = sp.getBoolean("cinema180", true),
                timelapseMs = sp.getLong("timelapseMs", 1000L),
            )
        }
    }
}

/**
 * Botões físicos que disparam a foto: volume, botão de câmera, S Pen (quando chega ao app)
 * e controles Bluetooth de selfie (que normalmente mandam "volume" ou "play/pause").
 */
object Teclas {
    @Volatile
    var ativo = false
    val disparos = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}
