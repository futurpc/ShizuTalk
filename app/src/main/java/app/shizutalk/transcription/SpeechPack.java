package app.shizutalk.transcription;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public enum SpeechPack {
    ENGLISH("en-parakeet-110m", SpeechModel.PARAKEET_EN, SpeechModel.TINY_EN_RU_UK, null, "en"),

    GERMAN("de-fastconformer", SpeechModel.FASTCONFORMER_DE, SpeechModel.TINY_FR_DE, null, "de"),

    RUSSIAN("ru-gigaam-v4", SpeechModel.GIGAAM_RU_EN, null, null, "ru", "en"),

    HEBREW("he-zipformer", SpeechModel.ZIPFORMER_HE, SpeechModel.TINY_HE, null, "he"),

    MULTILINGUAL("parakeet-ultra", SpeechModel.PARAKEET_ULTRA, null, null,
            "en", "es", "pt", "de", "fr", "ru", "it", "uk", "pl", "nl", "ro", "cs", "el", "hu",
            "sv", "bg", "da", "fi", "sk", "hr", "lt", "sl", "lv", "et", "mt"),

    ARABIC("ar-rumble", SpeechModel.RUMBLE, SpeechModel.TINY_AR, "Arabic", "ar"),

    HINDI("hi-rumble", SpeechModel.RUMBLE, SpeechModel.TINY_HI, "Hindi", "hi"),

    INDONESIAN("id-rumble", SpeechModel.RUMBLE, SpeechModel.TINY_ID, "Indonesian", "id"),

    JAPANESE("ja-haas", SpeechModel.HAAS_JA, null, null, "ja"),

    TURKISH("tr-rumble", SpeechModel.RUMBLE, SpeechModel.TINY_TR, "Turkish", "tr"),

    POLISH("pl-tinyasr", null, SpeechModel.TINY_PL, null, "pl"),

    UKRAINIAN("uk-tinyasr", null, SpeechModel.TINY_EN_RU_UK, null, "uk");

    public final String id;
    final SpeechModel model;
    final SpeechModel older;
    final String asrLanguage;

    public final List<String> langs;

    public final long minDeviceRamMb;

    SpeechPack(String id, SpeechModel standard, SpeechModel tiny, String asrLanguage, String... langs) {
        this.id = id;
        this.model = tiny != null ? tiny : standard;
        this.older = tiny != null ? standard : null;
        this.asrLanguage = asrLanguage;
        this.langs = Collections.unmodifiableList(Arrays.asList(langs));
        this.minDeviceRamMb = model.minDeviceRamMb;
    }

    public long bytes() {
        return model.bytes();
    }

    SpeechModel active(File root) {
        return older != null && !model.isUsable(root) && older.isUsable(root) ? older : model;
    }

    public boolean isSingleLanguage() {
        return langs.size() == 1;
    }

    public boolean isMultilingual() {
        return langs.size() > 2;
    }

    public String jobKey() {
        return "pack:" + model.id;
    }

    Set<SpeechModel> replacedModels(File root, SpeechPack chosen) {
        Set<SpeechModel> out = EnumSet.noneOf(SpeechModel.class);
        for (SpeechPack p : values()) {
            if (p.model == model && p.older != null && p.active(root) == model && chosen.active(root) != p.older) out.add(p.older);
        }
        return out;
    }

    List<SpeechPack> sharing(File root) {
        List<SpeechPack> out = new ArrayList<>();
        for (SpeechPack p : values()) if (p.active(root) == active(root)) out.add(p);
        return out;
    }

    public boolean isInstalled(File root) {
        return active(root).isUsable(root);
    }

    public boolean hasUpdate(File root) {
        return !model.isInstalled(root) && active(root).isUsable(root);
    }

    public long bytesOnDisk(File root) {
        return active(root).bytesOnDisk(root);
    }

    String languageOf(String text) {
        if (isSingleLanguage()) return langs.get(0);
        if (isMultilingual()) return "auto";
        int[] counts = new int[langs.size()];
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            if (!Character.isLetter(c)) continue;
            Character.UnicodeScript script = Character.UnicodeScript.of(c);
            for (int k = 0; k < counts.length; k++) if (scriptOf(langs.get(k)) == script) counts[k]++;
        }
        int best = 0;
        for (int k = 1; k < counts.length; k++) if (counts[k] > counts[best]) best = k;
        return langs.get(best);
    }

    private boolean hadPrevious(String id) {
        SpeechModel m = older == null ? model : older;
        return m.previous != null && m.previous.id.equals(id);
    }

    private static Character.UnicodeScript scriptOf(String lang) {
        switch (lang) {
            case "ru":
                return Character.UnicodeScript.CYRILLIC;
            case "he":
                return Character.UnicodeScript.HEBREW;
            default:
                return Character.UnicodeScript.LATIN;
        }
    }

    public static String displayName(String lang, Locale ui) {
        String s = new Locale(lang).getDisplayLanguage(ui);
        if (s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase(ui) + s.substring(1);
    }

    public static String normalize(String lang) {
        switch (lang) {
            case "iw":
                return "he";
            case "in":
                return "id";
            default:
                return lang;
        }
    }

    private static SpeechPack namedFor(String lang) {
        for (SpeechPack p : values()) if (!p.isMultilingual() && p.langs.get(0).equals(lang)) return p;
        return null;
    }

    public static SpeechPack forLocale(Locale locale) {
        SpeechPack named = namedFor(normalize(locale.getLanguage()));
        return named != null ? named : MULTILINGUAL;
    }

    public static List<SpeechPack> ordered(Locale locale) {
        List<SpeechPack> out = new ArrayList<>();
        for (SpeechPack p : values()) out.add(p);
        SpeechPack mine = forLocale(locale);
        out.remove(mine);
        out.add(0, mine);
        return out;
    }

    public static SpeechPack byId(String id, SpeechPack fallback) {
        for (SpeechPack p : values()) if (p.id.equals(id)) return p;
        for (SpeechPack p : values()) if (p.hadPrevious(id)) return p;
        return fallback;
    }
}
