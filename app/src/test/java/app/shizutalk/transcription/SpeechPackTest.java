package app.shizutalk.transcription;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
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
        Set<String> hashes = new HashSet<>();
        for (SpeechModel m : SpeechModel.values()) {
            assertTrue(m.id, ids.add(m.id));
            assertTrue(m.id, hashes.add(m.sha256[0]));
            assertEquals(m.files.length, m.fileBytes.length);
            assertEquals(m.files.length, m.sha256.length);
            for (String h : m.sha256) assertTrue(h, h.matches("[0-9a-f]{64}"));
            assertTrue(m.baseUrl.matches("https://huggingface.co/TelegramMessenger/TinyASR/resolve/[0-9a-f]{40}/models/"));
            assertTrue(m.id, m.bytes() < 45_000_000L);
        }
    }

    @Test
    public void everyLanguageHasItsOwnIdAndEveryModelIsUsed() {
        Set<String> ids = new HashSet<>();
        EnumSet<SpeechModel> used = EnumSet.noneOf(SpeechModel.class);
        for (SpeechPack p : SpeechPack.values()) {
            assertTrue(p.id, ids.add(p.id));
            assertEquals(p.id, Locale.forLanguageTag(p.id).toLanguageTag());
            used.add(p.model);
        }
        assertEquals(EnumSet.allOf(SpeechModel.class), used);
        assertEquals(75, SpeechPack.languages());
    }

    @Test
    public void languagesSitInTheModelNamedAfterThem() {
        for (SpeechPack p : SpeechPack.values()) {
            String base = p.code.split("[-_]")[0].toLowerCase(Locale.ROOT);
            assertTrue(p.id, Arrays.asList(p.model.id.substring("tiny-".length()).split("-")).contains(base));
        }
    }

    @Test
    public void savedChoicesFromOldVersionsKeepTheirLanguage() {
        assertEquals(SpeechPack.ENGLISH, SpeechPack.bySavedId("en-parakeet-110m", null));
        assertEquals(SpeechPack.GERMAN, SpeechPack.bySavedId("de-fastconformer", null));
        assertEquals(SpeechPack.RUSSIAN, SpeechPack.bySavedId("ru-gigaam-v3", null));
        assertEquals(SpeechPack.RUSSIAN, SpeechPack.bySavedId("ru-gigaam-v4", null));
        assertEquals(SpeechPack.HEBREW, SpeechPack.bySavedId("he-zipformer", null));
        assertEquals(SpeechPack.ARABIC, SpeechPack.bySavedId("ar-rumble", null));
        assertEquals(SpeechPack.JAPANESE, SpeechPack.bySavedId("ja-haas", null));
        assertEquals(SpeechPack.POLISH, SpeechPack.bySavedId("pl-tinyasr", null));
        assertEquals(SpeechPack.ITALIAN, SpeechPack.bySavedId("parakeet-ultra", SpeechPack.ITALIAN));
        assertEquals(SpeechPack.CHINESE_TRADITIONAL, SpeechPack.bySavedId("zh-Hant", null));
        assertNull(SpeechPack.bySavedId("nope", null));
    }

    @Test
    public void phoneLanguagePicksItsPack() {
        assertEquals(SpeechPack.ENGLISH, SpeechPack.forLocale(Locale.UK));
        assertEquals(SpeechPack.HEBREW, SpeechPack.forLocale(new Locale("iw")));
        assertEquals(SpeechPack.ARABIC, SpeechPack.forLocale(new Locale("ar", "EG")));
        assertEquals(SpeechPack.INDONESIAN, SpeechPack.forLocale(new Locale("in", "ID")));
        assertEquals(SpeechPack.INDONESIAN, SpeechPack.forLocale(new Locale("id")));
        assertEquals(SpeechPack.NORWEGIAN, SpeechPack.forLocale(new Locale("no")));
        assertEquals(SpeechPack.CHINESE, SpeechPack.forLocale(Locale.CHINA));
        assertEquals(SpeechPack.CHINESE_TRADITIONAL, SpeechPack.forLocale(Locale.TAIWAN));
        assertEquals(SpeechPack.CHINESE_TRADITIONAL, SpeechPack.forLocale(Locale.forLanguageTag("zh-Hant-HK")));
        assertEquals(SpeechPack.CHINESE, SpeechPack.forLocale(Locale.forLanguageTag("zh-Hans-HK")));
        assertEquals(SpeechPack.SERBIAN, SpeechPack.forLocale(new Locale("sr", "RS")));
        assertEquals(SpeechPack.SERBIAN_LATIN, SpeechPack.forLocale(Locale.forLanguageTag("sr-Latn-RS")));
        assertEquals(SpeechPack.UZBEK_CYRILLIC, SpeechPack.forLocale(Locale.forLanguageTag("uz-Cyrl-UZ")));
        assertEquals(SpeechPack.ENGLISH, SpeechPack.forLocale(new Locale("mt")));
        assertNull(SpeechPack.exact(new Locale("mt")));
    }

    @Test
    public void languagesOfOneModelShareTheDownload() throws IOException {
        File root = tmp.getRoot();
        assertEquals(Arrays.asList(SpeechPack.ENGLISH, SpeechPack.RUSSIAN, SpeechPack.UKRAINIAN), SpeechPack.RUSSIAN.sharing());
        assertEquals(Collections.singletonList(SpeechPack.HEBREW), SpeechPack.HEBREW.sharing());
        fill(SpeechModel.EN_RU_UK, root);
        for (SpeechPack p : SpeechPack.ENGLISH.sharing()) assertTrue(p.isInstalled(root));
        assertFalse(SpeechPack.SPANISH.isInstalled(root));
    }

    @Test
    public void settingsListOneRowPerDownloadUnlessALanguageWasUsed() throws IOException {
        File root = tmp.getRoot();
        fill(SpeechModel.EN_RU_UK, root);
        fill(SpeechModel.NL_SV_NO_DA_IS_AF, root);
        fill(SpeechModel.JA, root);
        assertEquals(Arrays.asList(SpeechPack.ENGLISH, SpeechPack.HEBREW, SpeechPack.RUSSIAN, SpeechPack.DANISH, SpeechPack.JAPANESE),
                SpeechPack.listed(SpeechPack.ENGLISH, Arrays.asList(SpeechPack.HEBREW, SpeechPack.ENGLISH),
                        Arrays.asList(SpeechPack.RUSSIAN, SpeechPack.DANISH, SpeechPack.KOREAN), root));
        assertEquals(Arrays.asList(SpeechPack.ENGLISH, SpeechPack.JAPANESE, SpeechPack.DUTCH),
                SpeechPack.listed(SpeechPack.ENGLISH, Collections.emptyList(), Collections.emptyList(), root));
    }

    @Test
    public void oldModelsAreRemovedAndNewOnesStay() throws IOException {
        File root = tmp.getRoot();
        fill(SpeechModel.HE, root);
        File old = new File(root, "parakeet-ultra");
        assertTrue(old.mkdirs());
        Files.write(new File(old, "encoder.int8.onnx").toPath(), new byte[]{1});
        PackDownloader.deleteUnknown(root);
        assertFalse(old.exists());
        assertTrue(SpeechPack.HEBREW.isInstalled(root));
        assertNotNull(root.list());
    }

    @Test
    public void aCutOffFileIsNotInstalled() throws IOException {
        File root = tmp.getRoot();
        fill(SpeechModel.JA, root);
        assertTrue(SpeechPack.JAPANESE.isInstalled(root));
        try (RandomAccessFile f = new RandomAccessFile(SpeechModel.JA.path(root, 0), "rw")) {
            f.setLength(10);
        }
        assertFalse(SpeechPack.JAPANESE.isInstalled(root));
    }

    private static void fill(SpeechModel m, File root) throws IOException {
        assertTrue(m.dir(root).mkdirs());
        for (int i = 0; i < m.files.length; i++) {
            try (RandomAccessFile f = new RandomAccessFile(m.path(root, i), "rw")) {
                f.setLength(m.fileBytes[i]);
            }
        }
    }
}
