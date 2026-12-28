package app.shizutalk.work

import app.shizutalk.search.Embedder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

object ModelTurn {
    private val _heavy = MutableStateFlow(0)
    val heavy: StateFlow<Int> = _heavy

    suspend fun <T> take(block: suspend () -> T): T {
        _heavy.update { it + 1 }
        try {
            Embedder.release()
            return block()
        } finally {
            _heavy.update { it - 1 }
        }
    }
}
