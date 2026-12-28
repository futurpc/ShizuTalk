/*
 * Adapted from scrcpy (https://github.com/Genymobile/scrcpy), files FakeContext.java and
 * Workarounds.java. Copyright (C) 2018 Genymobile, Copyright (C) 2018-2026 Romain Vimont.
 * Licensed under the Apache License, Version 2.0 (http://www.apache.org/licenses/LICENSE-2.0).
 *
 * Modified for ShizuTalk: only the AudioRecord path is kept, and the context is
 * presented as the shell package.
 */
package app.shizutalk.shell;

import android.annotation.SuppressLint;
import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.os.Looper;
import android.os.Parcel;
import android.os.Process;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

@SuppressLint({"PrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi", "DiscouragedPrivateApi"})
final class ShellAudioRecord {
    static final String SHELL_PACKAGE = "com.android.shell";

    private ShellAudioRecord() {
    }

    static final class ShellContext extends ContextWrapper {
        ShellContext(Context base) {
            super(base);
        }

        @Override
        public String getPackageName() {
            return SHELL_PACKAGE;
        }

        @Override
        public String getOpPackageName() {
            return SHELL_PACKAGE;
        }

        @Override
        public AttributionSource getAttributionSource() {
            return new AttributionSource.Builder(Process.SHELL_UID).setPackageName(SHELL_PACKAGE).build();
        }

        @Override
        public Context getApplicationContext() {
            return this;
        }
    }

    static Context systemContext() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getDeclaredMethod("currentActivityThread").invoke(null);
            if (thread == null) {
                Method systemMain = at.getDeclaredMethod("systemMain");
                thread = systemMain.invoke(null);
            }
            return (Context) at.getDeclaredMethod("getSystemContext").invoke(thread);
        } catch (Throwable t) {
            return null;
        }
    }

    @SuppressLint({"MissingPermission", "WrongConstant"})
    static AudioRecord create(Context context, int source, int sampleRate, int channelMask, int channels) {
        int encoding = AudioFormat.ENCODING_PCM_16BIT;
        int minBuffer = AudioRecord.getMinBufferSize(sampleRate, channelMask, encoding);
        int buffer = Math.max(minBuffer, 4096) * 8;
        try {
            AudioRecord.Builder b = new AudioRecord.Builder()
                    .setAudioSource(source)
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(encoding)
                            .setSampleRate(sampleRate)
                            .setChannelMask(channelMask)
                            .build())
                    .setBufferSizeInBytes(buffer);
            if (context != null) b.setContext(context);
            AudioRecord r = b.build();
            if (r.getState() == AudioRecord.STATE_INITIALIZED) return r;
            r.release();
        } catch (UnsupportedOperationException | NullPointerException | IllegalArgumentException e) {
        }
        return createByReflection(context, source, sampleRate, channelMask, channels, encoding, buffer);
    }

    @SuppressLint({"MissingPermission", "WrongConstant"})
    private static AudioRecord createByReflection(Context context, int source, int sampleRate, int channelMask,
                                                  int channels, int encoding, int buffer) {
        try {
            Constructor<AudioRecord> ctor = AudioRecord.class.getDeclaredConstructor(long.class);
            ctor.setAccessible(true);
            AudioRecord record = ctor.newInstance(0L);

            set(record, "mRecordingState", AudioRecord.RECORDSTATE_STOPPED);
            Looper looper = Looper.myLooper();
            if (looper == null) looper = Looper.getMainLooper();
            set(record, "mInitializationLooper", looper);

            AudioAttributes.Builder ab = new AudioAttributes.Builder();
            AudioAttributes.Builder.class.getMethod("setInternalCapturePreset", int.class).invoke(ab, source);
            AudioAttributes attributes = ab.build();
            set(record, "mAudioAttributes", attributes);

            Method paramCheck = AudioRecord.class.getDeclaredMethod("audioParamCheck", int.class, int.class, int.class);
            paramCheck.setAccessible(true);
            paramCheck.invoke(record, source, sampleRate, encoding);
            set(record, "mChannelCount", channels);
            set(record, "mChannelMask", channelMask);

            Method buffCheck = AudioRecord.class.getDeclaredMethod("audioBuffSizeCheck", int.class);
            buffCheck.setAccessible(true);
            buffCheck.invoke(record, buffer);

            int[] rate = {sampleRate};
            int[] session = {AudioManager.AUDIO_SESSION_ID_GENERATE};
            AttributionSource attribution = new AttributionSource.Builder(Process.SHELL_UID)
                    .setPackageName(SHELL_PACKAGE).build();
            Method asState = AttributionSource.class.getDeclaredMethod("asScopedParcelState");
            asState.setAccessible(true);
            int result;
            try (AutoCloseable state = (AutoCloseable) asState.invoke(attribution)) {
                Method getParcel = state.getClass().getDeclaredMethod("getParcel");
                getParcel.setAccessible(true);
                Parcel parcel = (Parcel) getParcel.invoke(state);

                Method setup = AudioRecord.class.getDeclaredMethod("native_setup", Object.class, Object.class,
                        int[].class, int.class, int.class, int.class, int.class, int[].class, Parcel.class,
                        long.class, int.class, int.class);
                setup.setAccessible(true);
                result = (int) setup.invoke(record, new WeakReference<>(record), attributes, rate, channelMask, 0,
                        record.getAudioFormat(), buffer, session, parcel, 0L, 0, 0);
            }
            if (result != AudioRecord.SUCCESS) return null;
            set(record, "mSampleRate", rate[0]);
            set(record, "mSessionId", session[0]);
            set(record, "mState", AudioRecord.STATE_INITIALIZED);
            return record;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void set(Object target, String name, Object value) throws ReflectiveOperationException {
        Field f = AudioRecord.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }
}
