package app.shizutalk.transcription;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SpeechPackTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void everyModelListsMatchingSizesAndHashes() {
        Set<String> ids = new HashSet<>();
        for (SpeechModel m : SpeechModel.values()) {
            assertTrue(m.id, ids.add(m.id));
            assertEquals(m.files.length, m.fileBytes.length);
            assertEquals(m.files.length, m.sha256.length);
            for (String h : m.sha256) assertTrue(h, h.matches("[0-9a-f]{64}"));
            assertTrue(m.baseUrl.startsWith("https://huggingface.co/") && m.baseUrl.endsWith("/"));
            assertTrue(m.baseUrl.matches(".*/resolve/[0-9a-f]{40}/.*"));
            if (m.previous != null) {
                assertEquals(m.files.length, m.previous.fileBytes.length);
                assertTrue(ids.add(m.previous.id));
            }
        }
    }

    @Test
    public void oldPackIdsStillSelectTheirLanguage() {
        assertEquals(SpeechPack.MULTILINGUAL, SpeechPack.byId("parakeet-v3", null));
        assertEquals(SpeechPack.RUSSIAN, SpeechPack.byId("ru-gigaam-v3", null));
        assertEquals(SpeechPack.HEBREW, SpeechPack.byId("he-zipformer", null));
        assertNull(SpeechPack.byId("nope", null));
    }

    @Test
    public void phoneLanguagePicksItsPack() {
        assertEquals(SpeechPack.ENGLISH, SpeechPack.forLocale(Locale.ENGLISH));
        assertEquals(SpeechPack.RUSSIAN, SpeechPack.forLocale(new Locale("ru")));
        assertEquals(SpeechPack.HEBREW, SpeechPack.forLocale(new Locale("iw")));
        assertEquals(SpeechPack.ARABIC, SpeechPack.forLocale(new Locale("ar", "EG")));
        assertEquals(SpeechPack.HINDI, SpeechPack.forLocale(new Locale("hi", "IN")));
        assertEquals(SpeechPack.INDONESIAN, SpeechPack.forLocale(new Locale("in", "ID")));
        assertEquals(SpeechPack.INDONESIAN, SpeechPack.forLocale(new Locale("id")));
        assertEquals(SpeechPack.JAPANESE, SpeechPack.forLocale(Locale.JAPAN));
        assertEquals(SpeechPack.TURKISH, SpeechPack.forLocale(new Locale("tr")));
        assertEquals(SpeechPack.MULTILINGUAL, SpeechPack.forLocale(Locale.ITALIAN));
        assertEquals(SpeechPack.MULTILINGUAL, SpeechPack.forLocale(Locale.KOREAN));
        assertEquals(SpeechPack.TURKISH, SpeechPack.ordered(new Locale("tr")).get(0));
    }

    @Test
    public void parakeetNeverStandsInForTheNewLanguages() {
        for (String lang : new String[]{"ja", "tr", "ar", "hi", "id"}) {
            SpeechPack pack = SpeechPack.forLocale(new Locale(lang));
            assertTrue(lang, pack.langs.contains(lang));
            assertFalse(lang, SpeechPack.MULTILINGUAL.langs.contains(lang));
        }
    }

    @Test
    public void deletingOneRumbleLanguageNamesAllFour() throws IOException {
        File root = tmp.newFolder("speech");
        fill(SpeechModel.RUMBLE.dir(root), SpeechModel.RUMBLE.files, SpeechModel.RUMBLE.fileBytes);
        List<SpeechPack> four = Arrays.asList(SpeechPack.ARABIC, SpeechPack.HINDI, SpeechPack.INDONESIAN, SpeechPack.TURKISH);
        for (SpeechPack p : four) assertEquals(four, p.sharing(root));
        assertEquals(Collections.singletonList(SpeechPack.JAPANESE), SpeechPack.JAPANESE.sharing(root));
        assertEquals(Collections.singletonList(SpeechPack.MULTILINGUAL), SpeechPack.MULTILINGUAL.sharing(root));
    }

    @Test
    public void tinyasrTakesOverOnlyAfterItsDownload() throws IOException {
        File root = tmp.newFolder("speech");
        SpeechPack he = SpeechPack.HEBREW;
        assertFalse(he.isInstalled(root));
        assertFalse(he.hasUpdate(root));
        assertEquals(SpeechModel.TINY_HE, he.active(root));

        fill(SpeechModel.ZIPFORMER_HE.dir(root), SpeechModel.ZIPFORMER_HE.files, SpeechModel.ZIPFORMER_HE.fileBytes);
        assertTrue(he.isInstalled(root));
        assertTrue(he.hasUpdate(root));
        assertEquals(SpeechModel.ZIPFORMER_HE, he.active(root));

        fill(SpeechModel.TINY_HE.dir(root), SpeechModel.TINY_HE.files, SpeechModel.TINY_HE.fileBytes);
        assertFalse(he.hasUpdate(root));
        assertEquals(SpeechModel.TINY_HE, he.active(root));
        assertEquals(Collections.singleton(SpeechModel.ZIPFORMER_HE), he.replacedModels(root, he));
        assertEquals(SpeechPack.HEBREW, SpeechPack.byId("he-zipformer", null));
        assertEquals(SpeechPack.RUSSIAN, SpeechPack.byId("ru-gigaam-v3", null));
        assertEquals(SpeechPack.UKRAINIAN, SpeechPack.forLocale(new Locale("uk")));
    }

    @Test
    public void theSharedOldModelStaysWhileTheChosenLanguageNeedsIt() throws IOException {
        File root = tmp.newFolder("speech");
        fill(SpeechModel.RUMBLE.dir(root), SpeechModel.RUMBLE.files, SpeechModel.RUMBLE.fileBytes);
        fill(SpeechModel.TINY_AR.dir(root), SpeechModel.TINY_AR.files, SpeechModel.TINY_AR.fileBytes);
        assertTrue(SpeechPack.ARABIC.replacedModels(root, SpeechPack.TURKISH).isEmpty());
        assertEquals(Collections.singleton(SpeechModel.RUMBLE), SpeechPack.ARABIC.replacedModels(root, SpeechPack.ARABIC));
        assertEquals(Collections.singleton(SpeechModel.RUMBLE), SpeechPack.ARABIC.replacedModels(root, SpeechPack.HEBREW));
        assertTrue(SpeechPack.HINDI.replacedModels(root, SpeechPack.HEBREW).isEmpty());
        assertTrue(SpeechPack.RUSSIAN.replacedModels(root, SpeechPack.RUSSIAN).isEmpty());
        assertEquals(Collections.singletonList(SpeechPack.ARABIC), SpeechPack.ARABIC.sharing(root));
        assertEquals(Arrays.asList(SpeechPack.HINDI, SpeechPack.INDONESIAN, SpeechPack.TURKISH), SpeechPack.TURKISH.sharing(root));
    }

    @Test
    public void ukrainianBringsTheNewEnglishModelAndReplacesTheOldOne() throws IOException {
        File root = tmp.newFolder("speech");
        fill(SpeechModel.PARAKEET_EN.dir(root), SpeechModel.PARAKEET_EN.files, SpeechModel.PARAKEET_EN.fileBytes);
        fill(SpeechModel.TINY_EN_RU_UK.dir(root), SpeechModel.TINY_EN_RU_UK.files, SpeechModel.TINY_EN_RU_UK.fileBytes);
        assertEquals(SpeechModel.TINY_EN_RU_UK, SpeechPack.ENGLISH.active(root));
        assertEquals(Collections.singleton(SpeechModel.PARAKEET_EN), SpeechPack.UKRAINIAN.replacedModels(root, SpeechPack.ENGLISH));
        assertEquals(Arrays.asList(SpeechPack.ENGLISH, SpeechPack.UKRAINIAN), SpeechPack.ENGLISH.sharing(root));
    }

    @Test
    public void russianPackCoversEnglishAndNamesBoth() {
        assertFalse(SpeechPack.RUSSIAN.isSingleLanguage());
        assertFalse(SpeechPack.RUSSIAN.isMultilingual());
        assertTrue(SpeechPack.MULTILINGUAL.isMultilingual());
        assertEquals("ru", SpeechPack.RUSSIAN.languageOf("Привет, как дела? Yes."));
        assertEquals("en", SpeechPack.RUSSIAN.languageOf("Hello, see you at five. Да."));
        assertEquals("auto", SpeechPack.MULTILINGUAL.languageOf("Hola"));
        assertEquals("ar", SpeechPack.ARABIC.languageOf("مرحبا"));
    }

    @Test
    public void previousDownloadKeepsWorkingUntilTheUpdateIsIn() throws IOException {
        File root = tmp.newFolder("speech");
        SpeechModel m = SpeechModel.GIGAAM_RU_EN;
        assertFalse(SpeechPack.RUSSIAN.isInstalled(root));

        fill(new File(root, m.previous.id), m.files, m.previous.fileBytes);
        assertTrue(SpeechPack.RUSSIAN.isInstalled(root));
        assertTrue(SpeechPack.RUSSIAN.hasUpdate(root));
        assertEquals(new File(root, "ru-gigaam-v3"), m.filesDir(root));
        assertTrue(m.path(root, 0).endsWith("ru-gigaam-v3/encoder.int8.onnx"));

        fill(m.dir(root), m.files, m.fileBytes);
        assertTrue(SpeechPack.RUSSIAN.isInstalled(root));
        assertFalse(SpeechPack.RUSSIAN.hasUpdate(root));
        assertEquals(m.dir(root), m.filesDir(root));

        PackDownloader.download(m, root, NO_PROGRESS, new Object());
        assertFalse(new File(root, "ru-gigaam-v3").exists());
        assertTrue(SpeechPack.RUSSIAN.isInstalled(root));
        assertEquals(m.bytes(), SpeechPack.RUSSIAN.bytesOnDisk(root));
    }

    @Test
    public void updateWaitsForTheSpeechLockBeforeDeletingTheOldFiles() throws Exception {
        File root = tmp.newFolder("speech");
        SpeechModel m = SpeechModel.GIGAAM_RU_EN;
        File old = new File(root, m.previous.id);
        fill(old, m.files, m.previous.fileBytes);
        fill(m.dir(root), m.files, m.fileBytes);
        Object lock = new Object();
        Throwable[] failed = new Throwable[1];
        Thread update = new Thread(() -> {
            try {
                PackDownloader.download(m, root, NO_PROGRESS, lock);
            } catch (Throwable t) {
                failed[0] = t;
            }
        });
        synchronized (lock) {
            update.start();
            long deadline = System.currentTimeMillis() + 10_000;
            while (update.isAlive() && update.getState() != Thread.State.BLOCKED && System.currentTimeMillis() < deadline) Thread.sleep(5);
            assertTrue(update.isAlive());
            assertTrue(old.isDirectory());
        }
        update.join(10_000);
        assertNull(failed[0]);
        assertFalse(old.exists());
        assertTrue(SpeechPack.RUSSIAN.isInstalled(root));
    }

    @Test
    public void halfDownloadedUpdateDoesNotCount() throws IOException {
        File root = tmp.newFolder("speech");
        SpeechModel m = SpeechModel.PARAKEET_ULTRA;
        fill(new File(root, "parakeet-v3"), m.files, m.previous.fileBytes);
        File dir = m.dir(root);
        assertTrue(dir.mkdirs());
        Files.write(new File(dir, "encoder.int8.onnx.part").toPath(), new byte[1024]);
        assertTrue(SpeechPack.MULTILINGUAL.isInstalled(root));
        assertTrue(SpeechPack.MULTILINGUAL.hasUpdate(root));
        assertEquals(new File(root, "parakeet-v3"), m.filesDir(root));

        PackDownloader.delete(m, root);
        assertFalse(SpeechPack.MULTILINGUAL.isInstalled(root));
        assertFalse(new File(root, "parakeet-v3").exists());
        assertFalse(dir.exists());
    }

    private static final PackDownloader.Progress NO_PROGRESS = new PackDownloader.Progress() {
        @Override
        public void onProgress(long done, long total) {
        }

        @Override
        public boolean isCancelled() {
            return false;
        }
    };

    private static void fill(File dir, String[] names, long[] sizes) throws IOException {
        for (int i = 0; i < names.length; i++) {
            File f = new File(dir, names[i]);
            File parent = f.getParentFile();
            if (parent != null) parent.mkdirs();
            try (RandomAccessFile r = new RandomAccessFile(f, "rw")) {
                r.setLength(sizes[i]);
            }
        }
    }
}
