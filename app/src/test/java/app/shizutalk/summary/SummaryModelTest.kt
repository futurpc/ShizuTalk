package app.shizutalk.summary

import app.shizutalk.search.SearchModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryModelTest {
    private val both = setOf(SummaryModel.GEMMA, SummaryModel.QWEN)

    @Test fun theChosenModelIsUsedWhenItIsDownloaded() {
        assertEquals(SummaryModel.QWEN, SummaryModel.inUse(SummaryModel.QWEN, both))
        assertEquals(SummaryModel.GEMMA, SummaryModel.inUse(SummaryModel.GEMMA, both))
    }

    @Test fun theDownloadedModelIsUsedWhileTheChosenOneIsMissing() {
        assertEquals(SummaryModel.QWEN, SummaryModel.inUse(SummaryModel.GEMMA, setOf(SummaryModel.QWEN)))
        assertEquals(SummaryModel.QWEN, SummaryModel.inUse(null, setOf(SummaryModel.QWEN)))
        assertNull(SummaryModel.inUse(SummaryModel.GEMMA, emptySet()))
    }

    @Test fun idsAndFilesAreDistinct() {
        SummaryModel.entries.forEach { assertEquals(it, SummaryModel.byId(it.id)) }
        assertNull(SummaryModel.byId("other"))
        assertNull(SummaryModel.byId(null))
        assertEquals(SummaryModel.entries.size, SummaryModel.entries.map { it.fileName }.toSet().size)
    }

    @Test fun onlyUnknownFilesAreStray() {
        SummaryModel.entries.forEach {
            assertFalse(SummaryModel.isStray(it.fileName))
            assertFalse(SummaryModel.isStray(it.partName))
        }
        assertTrue(SummaryModel.isStray("old-model.gguf"))
    }

    @Test fun theSearchModelLivesApartFromTheSummaryModels() {
        SummaryModel.entries.forEach {
            assertNotEquals(it.folder, SearchModel.folder)
            assertNotEquals(it.jobKey, SearchModel.jobKey)
            assertNotEquals(it.id, SearchModel.id)
        }
        assertFalse(SearchModel.isStray(SearchModel.fileName))
        assertFalse(SearchModel.isStray(SearchModel.partName))
        assertTrue(SearchModel.isStray("old-model.gguf"))
    }

    @Test fun eachModelGetsItsOwnChatFormat() {
        assertEquals("<|turn>system\nS<turn|>\n<|turn>user\nU<turn|>\n<|turn>model\n", SummaryModel.GEMMA.chat.prompt("S", "U"))
        assertEquals(
            "<|im_start|>system\nS<|im_end|>\n<|im_start|>user\nU<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n",
            SummaryModel.QWEN.chat.prompt("S", "U"),
        )
    }
}
