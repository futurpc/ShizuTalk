package app.shizutalk.transcription;

import android.icu.text.DisplayContext;
import android.icu.text.LocaleDisplayNames;
import android.icu.util.ULocale;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public enum SpeechPack {
    ENGLISH(SpeechModel.EN_RU_UK, "en"),
    RUSSIAN(SpeechModel.EN_RU_UK, "ru"),
    UKRAINIAN(SpeechModel.EN_RU_UK, "uk"),
    SPANISH(SpeechModel.EN_ES_IT_PT, "es"),
    ITALIAN(SpeechModel.EN_ES_IT_PT, "it"),
    PORTUGUESE(SpeechModel.EN_ES_IT_PT, "pt"),
    FRENCH(SpeechModel.FR_DE, "fr"),
    GERMAN(SpeechModel.FR_DE, "de"),
    HEBREW(SpeechModel.HE, "he"),
    ARABIC(SpeechModel.AR, "ar"),
    HINDI(SpeechModel.HI_MR_UR, "hi"),
    MARATHI(SpeechModel.HI_MR_UR, "mr"),
    URDU(SpeechModel.HI_MR_UR, "ur"),
    INDONESIAN(SpeechModel.ID_MS, "id"),
    MALAY(SpeechModel.ID_MS, "ms"),
    JAPANESE(SpeechModel.JA, "ja"),
    TURKISH(SpeechModel.TR_AZ, "tr"),
    AZERBAIJANI(SpeechModel.TR_AZ, "az"),
    POLISH(SpeechModel.PL_CS_SK, "pl"),
    CZECH(SpeechModel.PL_CS_SK, "cs"),
    SLOVAK(SpeechModel.PL_CS_SK, "sk"),
    DUTCH(SpeechModel.NL_SV_NO_DA_IS_AF, "nl"),
    SWEDISH(SpeechModel.NL_SV_NO_DA_IS_AF, "sv"),
    NORWEGIAN(SpeechModel.NL_SV_NO_DA_IS_AF, "nb", "no-Bokm\u00e5l"),
    NYNORSK(SpeechModel.NL_SV_NO_DA_IS_AF, "nn", "no-Nynorsk"),
    DANISH(SpeechModel.NL_SV_NO_DA_IS_AF, "da"),
    ICELANDIC(SpeechModel.NL_SV_NO_DA_IS_AF, "is"),
    AFRIKAANS(SpeechModel.NL_SV_NO_DA_IS_AF, "af"),
    BULGARIAN(SpeechModel.BG_SR_HR_BS_SL_MK, "bg"),
    SERBIAN(SpeechModel.BG_SR_HR_BS_SL_MK, "sr"),
    SERBIAN_LATIN(SpeechModel.BG_SR_HR_BS_SL_MK, "sr-Latn", "sr_latn"),
    CROATIAN(SpeechModel.BG_SR_HR_BS_SL_MK, "hr"),
    BOSNIAN(SpeechModel.BG_SR_HR_BS_SL_MK, "bs"),
    SLOVENIAN(SpeechModel.BG_SR_HR_BS_SL_MK, "sl"),
    MACEDONIAN(SpeechModel.BG_SR_HR_BS_SL_MK, "mk"),
    ROMANIAN(SpeechModel.RO_SQ, "ro"),
    ALBANIAN(SpeechModel.RO_SQ, "sq"),
    HUNGARIAN(SpeechModel.HU_FI_ET, "hu"),
    FINNISH(SpeechModel.HU_FI_ET, "fi"),
    ESTONIAN(SpeechModel.HU_FI_ET, "et"),
    GREEK(SpeechModel.EL, "el"),
    LITHUANIAN(SpeechModel.LT_LV, "lt"),
    LATVIAN(SpeechModel.LT_LV, "lv"),
    BELARUSIAN(SpeechModel.BE, "be"),
    GEORGIAN(SpeechModel.KA_HY, "ka"),
    ARMENIAN(SpeechModel.KA_HY, "hy"),
    KAZAKH(SpeechModel.KK_KY, "kk"),
    KYRGYZ(SpeechModel.KK_KY, "ky"),
    TATAR(SpeechModel.TT_BA, "tt"),
    BASHKIR(SpeechModel.TT_BA, "ba"),
    UZBEK(SpeechModel.UZ, "uz", "uz-Latn"),
    UZBEK_CYRILLIC(SpeechModel.UZ, "uz-Cyrl"),
    TURKMEN(SpeechModel.TK, "tk"),
    TAJIK(SpeechModel.TG, "tg"),
    MONGOLIAN(SpeechModel.MN, "mn"),
    PERSIAN(SpeechModel.FA, "fa"),
    KURDISH(SpeechModel.KU, "ku", "ku-Kurmanji"),
    KURDISH_SORANI(SpeechModel.KU, "ckb", "ku-Sorani"),
    AMHARIC(SpeechModel.AM, "am"),
    BENGALI(SpeechModel.BN, "bn"),
    GUJARATI(SpeechModel.GU_BN_PA_SI_OR_AS, "gu"),
    PUNJABI(SpeechModel.GU_BN_PA_SI_OR_AS, "pa"),
    SINHALA(SpeechModel.GU_BN_PA_SI_OR_AS, "si"),
    ODIA(SpeechModel.GU_BN_PA_SI_OR_AS, "or"),
    ASSAMESE(SpeechModel.GU_BN_PA_SI_OR_AS, "as"),
    TAMIL(SpeechModel.TA_TE_KN_ML, "ta"),
    TELUGU(SpeechModel.TA_TE_KN_ML, "te"),
    KANNADA(SpeechModel.TA_TE_KN_ML, "kn"),
    MALAYALAM(SpeechModel.TA_TE_KN_ML, "ml"),
    THAI(SpeechModel.TH_LO, "th"),
    LAO(SpeechModel.TH_LO, "lo"),
    VIETNAMESE(SpeechModel.VI, "vi"),
    KHMER(SpeechModel.EN_KM, "km"),
    BURMESE(SpeechModel.MY, "my"),
    KOREAN(SpeechModel.KO, "ko"),
    CHINESE(SpeechModel.ZH, "zh-Hans"),
    CHINESE_TRADITIONAL(SpeechModel.ZH, "zh-Hant"),
    CANTONESE(SpeechModel.YUE, "yue");

    public final String id;
    final SpeechModel model;
    final String code;

    SpeechPack(SpeechModel model, String id) {
        this(model, id, id);
    }

    SpeechPack(SpeechModel model, String id, String code) {
        this.model = model;
        this.id = id;
        this.code = code;
    }

    public long bytes() {
        return model.bytes();
    }

    public String jobKey() {
        return "pack:" + model.id;
    }

    public boolean isInstalled(File root) {
        return model.isInstalled(root);
    }

    public List<SpeechPack> sharing() {
        List<SpeechPack> out = new ArrayList<>();
        for (SpeechPack p : values()) if (p.model == model) out.add(p);
        return out;
    }

    public static List<SpeechPack> listed(SpeechPack current, List<SpeechPack> phone, List<SpeechPack> used, File root) {
        Set<SpeechPack> out = new LinkedHashSet<>();
        out.add(current);
        out.addAll(phone);
        for (SpeechPack p : used) if (p.isInstalled(root)) out.add(p);
        Set<SpeechModel> covered = EnumSet.noneOf(SpeechModel.class);
        for (SpeechPack p : out) covered.add(p.model);
        for (SpeechPack p : values()) if (p.isInstalled(root) && covered.add(p.model)) out.add(p);
        return new ArrayList<>(out);
    }

    public static List<SpeechPack> installed(List<SpeechPack> first, File root) {
        Set<SpeechModel> models = EnumSet.noneOf(SpeechModel.class);
        for (SpeechModel m : SpeechModel.values()) if (m.isInstalled(root)) models.add(m);
        Set<SpeechPack> out = new LinkedHashSet<>();
        for (SpeechPack p : first) if (models.contains(p.model)) out.add(p);
        for (SpeechPack p : values()) if (models.contains(p.model)) out.add(p);
        return new ArrayList<>(out);
    }

    public boolean writesLatin() {
        return "Latn".equals(ULocale.addLikelySubtags(ULocale.forLanguageTag(id)).getScript());
    }

    public String title(Locale ui) {
        return LocaleDisplayNames.getInstance(ULocale.forLocale(ui), DisplayContext.DIALECT_NAMES, DisplayContext.CAPITALIZATION_FOR_UI_LIST_OR_MENU)
                .localeDisplayName(ULocale.forLanguageTag(id));
    }

    public static SpeechPack forLocale(Locale locale) {
        SpeechPack exact = exact(locale);
        return exact != null ? exact : ENGLISH;
    }

    public static SpeechPack exact(Locale locale) {
        return byId(idOf(locale));
    }

    public static int languages() {
        int n = 0;
        for (SpeechPack p : values()) if (Locale.forLanguageTag(p.id).getScript().isEmpty()) n++;
        return n + 1;
    }

    static String idOf(Locale locale) {
        String script = locale.getScript();
        String lang = locale.getLanguage();
        switch (lang) {
            case "iw":
                return "he";
            case "in":
                return "id";
            case "no":
                return "nb";
            case "zh":
                boolean traditional = script.isEmpty() ? locale.getCountry().matches("TW|HK|MO") : script.equals("Hant");
                return traditional ? "zh-Hant" : "zh-Hans";
            case "sr":
                return script.equals("Latn") ? "sr-Latn" : "sr";
            case "uz":
                return script.equals("Cyrl") ? "uz-Cyrl" : "uz";
            default:
                return lang;
        }
    }

    public static SpeechPack byId(String id) {
        for (SpeechPack p : values()) if (p.id.equals(id)) return p;
        return null;
    }

    public static SpeechPack bySavedId(String id, SpeechPack fallback) {
        SpeechPack exact = byId(id);
        if (exact == null && id.indexOf('-') > 0) exact = byId(id.substring(0, id.indexOf('-')));
        return exact != null ? exact : fallback;
    }
}
