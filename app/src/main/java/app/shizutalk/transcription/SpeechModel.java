package app.shizutalk.transcription;

import java.io.File;

enum SpeechModel {
    PARAKEET_EN("en-parakeet-110m", Engine.NEMO_TRANSDUCER,
            "https://huggingface.co/punitd/sherpa-onnx-nemo-parakeet_tdt_transducer_110m-en-36000-int8/resolve/66a4fa70643dc7ce25c9b38b2f87e1b35ddad33d/",
            new String[]{"encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"},
            new long[]{131_113_202L, 3_955_863L, 1_411_403L, 9_953L},
            new String[]{
                    "0f35509ddeb9b39002fb077d979a9fe74f06eb0bc4dd5c34f512f82e5111d657",
                    "f7c331c5504c2e593c76ed22b728e3f554af6c4a383dde862e719ced08b1da19",
                    "bf7dff69e9f2cdbe9943d70da358f38b361c115ba0105bae7e908e0d6ec782f6",
                    "450e56bd2f036fe5b6aa821865838cc5aa9d8b0106134ce9a9ba0664abe6cd10"},
            2_000L, null),

    FASTCONFORMER_DE("de-fastconformer", Engine.NEMO_TRANSDUCER,
            "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-transducer-stt_de_fastconformer_hybrid_large_pc-int8/resolve/df32693bc4328136c455af24035a5ee1ec708df0/",
            new String[]{"encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"},
            new long[]{131_114_014L, 3_955_863L, 1_408_183L, 10_686L},
            new String[]{
                    "10fbb959c36c461afb02ea87c109119eb001f30e91a130663bd6d5bbcba74ba9",
                    "4633a4b0a3f21f7ace4df02e772f5b5e63d45f84a71ee1e2660998fc4beb46ad",
                    "80f493f2885f6ccbd9cf9c20f4b6c616c2eb6dae48df6a5d4a0653354f7fe66b",
                    "abb1136142604d6d1766ad5060bd4f4b1048d7a096cd094b2d40eec3e666be9f"},
            2_000L, null),

    GIGAAM_RU_EN("ru-gigaam-v4", Engine.NEMO_TRANSDUCER,
            "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-transducer-punct-giga-am-v4-ru-en-2026-11-28/resolve/963201ca6ea635f0c37efa8b1d1ab62f9b47cdb1/",
            new String[]{"encoder.int8.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt"},
            new long[]{240_077_125L, 4_600_143L, 2_712_927L, 9_982L},
            new String[]{
                    "fb46dc31e87e4984dae9a2505dceb2cb9bf7b45dc12992dd09425dc0a773ce9d",
                    "af4b2b18119edd8886f7f1707e425fdf6d33b04fecee10694946c097b75073d2",
                    "5dd00da87105cefba92ee239a04d6e1fdb8b22c3e8240223aa435da732828aee",
                    "4af4f59269ff664ea6a55838b12fa0cb5e07bd5e019202b4d38b3fbc9275e923"},
            2_000L,
            new Previous("ru-gigaam-v3", new long[]{224_570_820L, 4_600_132L, 2_712_896L, 13_354L})),

    ZIPFORMER_HE("he-zipformer", Engine.STREAMING_ZIPFORMER,
            "https://huggingface.co/ivrit-ai/zipformer2-66m-streaming-he/resolve/ee769a2a13b887f91572eec349458bfb0fe79e7a/sherpa-onnx/",
            new String[]{"encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"},
            new long[]{70_478_964L, 1_049_105L, 771_805L, 17_086L},
            new String[]{
                    "6c6febcb74a09435315a1d872a6539f6e7fc2c333533f14c74edc0e85c49ffcd",
                    "feb03e7c8aa761593a9284a6fa1e91259be3702de75f630062256c1a59c5a906",
                    "1d2c6d8e6dabc5eb52de52e95718e9bdfbffbfe7ead3808fb5ffd74e83bd9cae",
                    "e4ebb5e72a6aeef47437a55fa2308ebbedb7c51c557de7a89bf965c23ea9af4a"},
            2_000L, null),

    PARAKEET_ULTRA("parakeet-ultra", Engine.NEMO_TRANSDUCER,
            "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-ultra-int8/resolve/402e1190ce85b9793118ee223db21fb0d12f52db/",
            new String[]{"encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"},
            new long[]{652_282_345L, 11_845_274L, 6_355_277L, 93_939L},
            new String[]{
                    "b43072e1b721f18a3df03fcfeb763ff7c4debdf29843598a3aba2f703e2780a3",
                    "1fab98fe6c12aded87d2da66272cc9e148d0a0044ce3850a12fe56302ec4a922",
                    "8a71aaccfdba3d451775507a889afd2257d2e754463fd81095a8c8f290f924c2",
                    "d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"},
            3_500L,
            new Previous("parakeet-v3", new long[]{652_282_294L, 11_845_274L, 6_355_277L, 93_939L})),

    RUMBLE("rumble-2-flash", Engine.QWEN3_ASR,
            "https://huggingface.co/csukuangfj/sherpa-onnx-rumble-2-flash-int8-2026-12-04/resolve/aab9cec2de7fd216fe9e1ff3320b3ad6456cf345/",
            new String[]{"conv_frontend.onnx", "encoder.int8.onnx", "decoder.int8.onnx",
                    "tokenizer/vocab.json", "tokenizer/merges.txt", "tokenizer/tokenizer_config.json"},
            new long[]{44_147_300L, 177_181_270L, 426_401_381L, 1_961_918L, 1_075_910L, 13_640L},
            new String[]{
                    "4d705c520fc7cd77faed8443ca62adb342378b64582d342a89d60a8b9567b0cd",
                    "929b6873de1261ef9fa50a8c875fd0af44bb095d042ecb67c7d1db93c3254cae",
                    "cce835bdd140e68fb1e7fdae13b54f39137c835545176418e9798cc60d7d1caa",
                    "c5e356c0638515539c196bca5da724fcf35a91fceaf1a2204c2a7193adc21059",
                    "ca57770275b525f8766ed68bf4b2d1d66b85adc41b06d8b5686cc3ca2b808aa9",
                    "aff598d797fad6076b5cae243cdec760d3502f20aa5754f3c7f55ae4877fc5cb"},
            3_500L, null),

    HAAS_JA("ja-haas", Engine.NEMO_TRANSDUCER,
            "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-haas-ja-v1.0-int8/resolve/590e659cbb14dc72b709fb0d41a5a7239e9239f3/",
            new String[]{"encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"},
            new long[]{652_283_116L, 3_999_407L, 3_057_993L, 28_704L},
            new String[]{
                    "3c9223f05eb8fb24901709c8b56cfe56459fa01f6702c824085ca16fd979e16f",
                    "908f927904f173b887df5c8b856a0111b813371f92971084ec8bc1eaff996dfa",
                    "bbd7583a0cad71cc5314d2076057cf7a36de62f9298f708211d9584a6dbbf196",
                    "ec78b13c5d9f156cf0d5fdbd6b5aec5785680f319c92630c11d5d11b14b83a84"},
            3_500L, null),

    TINY_HE("tiny-he", "he.tzf.gz", 37_799_563L,
            "dcda824d137c690816796803af6dfccaab82beb3a1d9387e446803b12aa2d365"),

    TINY_EN_RU_UK("tiny-en-ru-uk", "en-ru-uk.tzf.gz", 33_400_935L,
            "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53"),

    TINY_FR_DE("tiny-fr-de", "fr-de.tzf.gz", 32_274_593L,
            "bad824503ae2250abab9004e36e863746e540209e01200a2294314e185a6b226"),

    TINY_AR("tiny-ar", "ar.tzf.gz", 31_288_180L,
            "ab77dcb6a17fd2b4b0d0ecf1534f6b1147ab28dbabcd6e5a4c4340bdd5eeb4e3"),

    TINY_HI("tiny-hi-mr-ur", "hi-mr-ur.tzf.gz", 31_845_582L,
            "e3e961db0dfb0fc7508b70015280a1e7aae97d5a458840ca08b7d475e59a94ed"),

    TINY_ID("tiny-id-ms", "id-ms.tzf.gz", 31_307_736L,
            "5f4dc3a9a59b4ffbac3dfcef3cbd487c1859cb3967f38c1400e7a85230ae7eac"),

    TINY_TR("tiny-tr-az", "tr-az.tzf.gz", 31_313_496L,
            "8c24de3262e4615cb0734a32be7ebf9e48eaddf60d9a9bfd4f95d16bb0691a78"),

    TINY_PL("tiny-pl-cs-sk", "pl-cs-sk.tzf.gz", 31_813_763L,
            "66ecf9a7b787e9dc77e8b1eb56357e38f309101ea8c531825b34961f8da891fd");

    enum Engine {
        STREAMING_ZIPFORMER,

        NEMO_TRANSDUCER,

        QWEN3_ASR,

        TINYASR
    }

    static final class Previous {
        final String id;
        final long[] fileBytes;

        Previous(String id, long[] fileBytes) {
            this.id = id;
            this.fileBytes = fileBytes;
        }
    }

    final String id;
    final Engine engine;
    final String baseUrl;
    final String[] files;
    final long[] fileBytes;
    final String[] sha256;
    final long minDeviceRamMb;
    final Previous previous;

    SpeechModel(String id, Engine engine, String baseUrl, String[] files, long[] fileBytes, String[] sha256,
                long minDeviceRamMb, Previous previous) {
        this.id = id;
        this.engine = engine;
        this.baseUrl = baseUrl;
        this.files = files;
        this.fileBytes = fileBytes;
        this.sha256 = sha256;
        this.minDeviceRamMb = minDeviceRamMb;
        this.previous = previous;
    }

    SpeechModel(String id, String file, long bytes, String sha256) {
        this(id, Engine.TINYASR,
                "https://huggingface.co/TelegramMessenger/TinyASR/resolve/7a22af6ecb5b28aab96afb92be6b528b079a4d7d/models/",
                new String[]{file, "silero_vad.onnx.gz"},
                new long[]{bytes, 1_936_861L},
                new String[]{sha256, "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13"},
                2_000L, null);
    }

    long bytes() {
        long sum = 0;
        for (long b : fileBytes) sum += b;
        return sum;
    }

    File dir(File root) {
        return new File(root, id);
    }

    File previousDir(File root) {
        return previous == null ? null : new File(root, previous.id);
    }

    boolean isInstalled(File root) {
        return complete(dir(root), fileBytes);
    }

    boolean hasPrevious(File root) {
        return previous != null && complete(previousDir(root), previous.fileBytes);
    }

    boolean isUsable(File root) {
        return isInstalled(root) || hasPrevious(root);
    }

    File filesDir(File root) {
        return !isInstalled(root) && hasPrevious(root) ? previousDir(root) : dir(root);
    }

    String path(File root, int index) {
        return new File(filesDir(root), files[index]).getAbsolutePath();
    }

    long bytesOnDisk(File root) {
        long sum = sizeOf(dir(root));
        File old = previousDir(root);
        if (old != null) sum += sizeOf(old);
        return sum;
    }

    private boolean complete(File dir, long[] sizes) {
        for (int i = 0; i < files.length; i++) {
            File f = new File(dir, files[i]);
            if (!f.isFile() || f.length() != sizes[i]) return false;
        }
        return true;
    }

    private static long sizeOf(File f) {
        if (f.isFile()) return f.length();
        long sum = 0;
        File[] children = f.listFiles();
        if (children != null) for (File c : children) sum += sizeOf(c);
        return sum;
    }
}
