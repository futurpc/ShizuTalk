package app.shizutalk.summary

import androidx.annotation.StringRes
import app.shizutalk.R

interface ModelFile {
    val id: String
    val folder: String
    val url: String
    val fileName: String
    val sha256: String
    val bytes: Long
    val jobKey: String
    val partName: String get() = "$fileName.part"
    @get:StringRes val downloadingText: Int
    @get:StringRes val failedText: Int

    fun isStray(name: String): Boolean = name != fileName && name != partName
}

enum class SummaryModel(
    override val id: String,
    @StringRes val title: Int,
    @StringRes val hint: Int,
    override val url: String,
    override val fileName: String,
    override val sha256: String,
    override val bytes: Long,
    val chat: ChatFormat,
) : ModelFile {
    GEMMA(
        id = "gemma-4-e2b",
        title = R.string.summary_model_gemma,
        hint = R.string.summary_model_gemma_hint,
        url = "https://huggingface.co/unsloth/gemma-4-E2B-it-qat-GGUF/resolve/66a399f68ddd113b06dff02fca9523e55465d11d/gemma-4-E2B-it-qat-UD-Q4_K_XL.gguf",
        fileName = "gemma-4-e2b-q4_k_xl.gguf",
        sha256 = "e531007218dfab990486a5de7676a6932d6ea8dea233d1f698d7c21cf8a16889",
        bytes = 2_620_370_976L,
        chat = ChatFormat.GEMMA,
    ),
    QWEN(
        id = "qwen3.5-2b",
        title = R.string.summary_model_qwen,
        hint = R.string.summary_model_qwen_hint,
        url = "https://github.com/yogevx/ShizuTalk/releases/download/summary-model-1/qwen3.5-2b-q6_k.gguf",
        fileName = "qwen3.5-2b-q6_k.gguf",
        sha256 = "e558424351a23596735f874257f741c554b2d5f435b2b26b0a78aef51fe33701",
        bytes = 1_606_322_176L,
        chat = ChatFormat.CHATML,
    );

    override val folder: String get() = "summary"
    override val jobKey: String get() = "summary-model-$id"
    override val downloadingText: Int get() = R.string.notif_downloading_summary_model
    override val failedText: Int get() = R.string.problem_download_model

    override fun isStray(name: String): Boolean = Companion.isStray(name)

    companion object {
        fun byId(id: String?): SummaryModel? = entries.firstOrNull { it.id == id }

        fun inUse(chosen: SummaryModel?, installed: Set<SummaryModel>): SummaryModel? =
            chosen?.takeIf { it in installed } ?: entries.firstOrNull { it in installed }

        fun isStray(name: String): Boolean = entries.none { name == it.fileName || name == it.partName }
    }
}

enum class ChatFormat {
    CHATML {
        override fun prompt(system: String, user: String) =
            "<|im_start|>system\n$system<|im_end|>\n<|im_start|>user\n$user<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n"
    },
    GEMMA {
        override fun prompt(system: String, user: String) =
            "<|turn>system\n$system<turn|>\n<|turn>user\n$user<turn|>\n<|turn>model\n"
    };

    abstract fun prompt(system: String, user: String): String
}
