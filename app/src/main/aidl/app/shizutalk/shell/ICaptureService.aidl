package app.shizutalk.shell;

import android.os.Bundle;
import android.os.ParcelFileDescriptor;

interface ICaptureService {
    void destroy() = 16777114;

    String start(in ParcelFileDescriptor output, int mode) = 1;

    Bundle stop() = 2;

    boolean isRecording() = 3;

    Bundle probe() = 4;

    int version() = 5;

    String startWith(in ParcelFileDescriptor output, int mode, in Bundle options) = 7;

    boolean retire() = 8;

    String audioState() = 9;

    String telecomState() = 10;

    String callNotice(String packageName) = 11;

    boolean allowFloatingButton() = 12;

    boolean allowSettings() = 13;

    boolean relaunch(String token) = 14;

    void watchCalls() = 15;
}
