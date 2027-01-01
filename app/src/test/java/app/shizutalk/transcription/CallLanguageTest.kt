package app.shizutalk.transcription

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

class CallLanguageTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun choose(vararg wanted: String?, installed: (SpeechPack) -> Boolean = { true }) =
        Speech.first(wanted.toList(), installed) ?: SpeechPack.ENGLISH

    private fun install(model: SpeechModel) = model.files.indices.forEach { i ->
        val f = File(model.path(tmp.root, i))
        f.parentFile!!.mkdirs()
        RandomAccessFile(f, "rw").use { it.setLength(model.fileBytes[i]) }
    }

    @Test
    fun theLanguageChosenForACallWins() {
        assertEquals(SpeechPack.RUSSIAN, choose("ru"))
    }

    @Test
    fun theLanguageOfAContactIsUsedUnlessTheCallHasItsOwn() {
        assertEquals(SpeechPack.RUSSIAN, choose(null, "ru"))
        assertEquals(SpeechPack.HEBREW, choose("he", "ru"))
        assertEquals(SpeechPack.RUSSIAN, choose("he", "ru") { it != SpeechPack.HEBREW })
    }

    @Test
    fun aCallWithoutItsOwnLanguageUsesTheMainOne() {
        assertEquals(SpeechPack.ENGLISH, choose(null))
        assertEquals(SpeechPack.ENGLISH, choose("nope"))
    }

    @Test
    fun aLanguageThatIsNoLongerDownloadedFallsBackToTheMainOne() {
        assertEquals(SpeechPack.ENGLISH, choose("he") { it != SpeechPack.HEBREW })
    }

    @Test
    fun onlyDownloadedLanguagesAreOfferedAndTheUsualOnesComeFirst() {
        assertTrue(SpeechPack.installed(listOf(SpeechPack.ENGLISH), tmp.root).isEmpty())
        install(SpeechModel.EN_RU_UK)
        install(SpeechModel.HE)
        assertEquals(
            listOf(SpeechPack.RUSSIAN, SpeechPack.HEBREW, SpeechPack.ENGLISH, SpeechPack.UKRAINIAN),
            SpeechPack.installed(listOf(SpeechPack.RUSSIAN, SpeechPack.FRENCH, SpeechPack.HEBREW), tmp.root),
        )
    }
}
