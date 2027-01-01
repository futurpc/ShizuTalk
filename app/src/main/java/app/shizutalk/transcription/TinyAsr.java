package app.shizutalk.transcription;

import java.io.IOException;

final class TinyAsr {
    static {
        System.loadLibrary("shizutalk_tinyasr");
    }

    private TinyAsr() {
    }

    static native int pin();

    static native void unpin();

    static native long load(String asrPath, String vadPath, int threads) throws IOException;

    static native void free(long models);

    static native long fileNew(long models, String language, int beam, byte[] names) throws IOException;

    static native void filePush(long file, float[] pcm, int n);

    static native void fileFinish(long file);

    static native byte[] fileNext(long file);

    static native void fileFree(long file);

    static native long lidNew(byte[] model, String vadPath, int threads) throws IOException;

    static native String lidDetect(long lid, float[] pcm, int n, String candidates, float[] sure);

    static native void lidFree(long lid);
}
