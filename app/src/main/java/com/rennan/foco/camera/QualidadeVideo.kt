package com.rennan.foco.camera

import androidx.camera.video.Quality

/** Qualidades de vídeo oferecidas. [mbps] é uma estimativa para calcular o tempo livre no celular. */
enum class QualidadeVideo(val rotulo: String, val qualidade: Quality, val fps: Int, val mbps: Int) {
    UHD_30("4K · 30", Quality.UHD, 30, 50),
    UHD_24("4K · 24", Quality.UHD, 24, 42),
    FHD_60("1080 · 60", Quality.FHD, 60, 30),
    FHD_30("1080 · 30", Quality.FHD, 30, 17),
    FHD_24("1080 · 24", Quality.FHD, 24, 15),
}
