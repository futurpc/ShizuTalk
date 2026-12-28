package app.shizutalk.search

import app.shizutalk.R
import app.shizutalk.summary.ModelFile

object SearchModel : ModelFile {
    override val id = "bge-m3"
    override val folder = "search-model"
    override val url = "https://huggingface.co/gpustack/bge-m3-GGUF/resolve/2d48f1737679ad900d5c26c5aad5410e9c70fdca/bge-m3-Q4_K_M.gguf"
    override val fileName = "bge-m3-q4_k_m.gguf"
    override val sha256 = "6d39681b26c61279ac1f82db35a04a05009e94c415b51c858ff571489a82fc06"
    override val bytes = 437_778_496L
    override val jobKey = "search-model"
    override val downloadingText = R.string.notif_downloading_search_model
    override val failedText = R.string.problem_download_search_model

    const val DIMENSIONS = 1024
    const val INDEX_VERSION = "bge-m3-q4km-c500-1"
}
