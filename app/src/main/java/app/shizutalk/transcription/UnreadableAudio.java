package app.shizutalk.transcription;

import java.io.IOException;

public final class UnreadableAudio extends IOException {
    public UnreadableAudio(Throwable cause) {
        super(cause);
    }
}
