package app.shizutalk.transcription;

import app.shizutalk.R;
import app.shizutalk.work.ShownError;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.CancellationException;

final class PackDownloader {
    interface Progress {
        void onProgress(long done, long total);

        boolean isCancelled();
    }

    private PackDownloader() {
    }

    static void download(SpeechModel model, File root, Progress progress) throws IOException {
        File dir = model.dir(root);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);

        long total = model.bytes();
        long have = 0;
        for (int i = 0; i < model.files.length; i++) {
            File target = new File(dir, model.files[i]);
            File part = new File(dir, model.files[i] + ".part");
            if (target.isFile() && target.length() == model.fileBytes[i]) have += model.fileBytes[i];
            else if (part.isFile()) have += Math.min(part.length(), model.fileBytes[i]);
        }

        long needed = total - have + 200L * 1024 * 1024;
        if (dir.getUsableSpace() < needed) throw new ShownError(R.string.error_no_space);

        long before = 0;
        for (int i = 0; i < model.files.length; i++) {
            String name = model.files[i];
            long size = model.fileBytes[i];
            File target = new File(dir, name);
            if (target.isFile() && target.length() == size) {
                before += size;
                continue;
            }
            File part = new File(dir, name + ".part");
            File parent = part.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot create " + parent);
            fetch(model.baseUrl + name, part, size, before, total, progress);
            if (part.length() != size || !model.sha256[i].equals(sha256(part))) {
                part.delete();
                throw new ShownError(R.string.error_download_damaged);
            }
            if (target.exists())
                target.delete();
            if (!part.renameTo(target)) throw new IOException("Cannot rename " + part);
            before += size;
        }
        progress.onProgress(total, total);
    }

    private static void fetch(String url, File part, long size, long before, long total,
                              Progress progress) throws IOException {
        long offset = part.isFile() ? part.length() : 0;
        if (offset > size) {
            part.delete();
            offset = 0;
        }
        if (offset == size) return;
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(20_000);
        c.setReadTimeout(60_000);
        if (offset > 0) c.setRequestProperty("Range", "bytes=" + offset + "-");
        try {
            int code = c.getResponseCode();
            boolean append;
            if (code == HttpURLConnection.HTTP_PARTIAL && offset > 0) {
                append = true;
            } else if (code == HttpURLConnection.HTTP_OK) {
                append = false;
                offset = 0;
            } else {
                throw new IOException("HTTP " + code);
            }
            try (InputStream in = c.getInputStream();
                 OutputStream out = new FileOutputStream(part, append)) {
                byte[] buf = new byte[256 * 1024];
                long done = offset;
                long lastReport = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (progress.isCancelled()) throw new CancellationException();
                    out.write(buf, 0, n);
                    done += n;
                    if (done - lastReport > 1024 * 1024) {
                        lastReport = done;
                        progress.onProgress(before + done, total);
                    }
                }
            }
        } finally {
            c.disconnect();
        }
    }

    private static String sha256(File f) throws IOException {
        java.security.MessageDigest md;
        try {
            md = java.security.MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        try (InputStream in = new java.io.FileInputStream(f)) {
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder(64);
        for (byte b : md.digest()) sb.append(String.format(java.util.Locale.ROOT, "%02x", b));
        return sb.toString();
    }

    static void delete(SpeechModel model, File root) {
        deleteTree(model.dir(root));
    }

    static boolean deleteUnknown(File root) {
        boolean deleted = false;
        File[] children = root.listFiles();
        if (children != null) for (File c : children) if (!SpeechModel.isKnown(c.getName())) {
            deleteTree(c);
            deleted = true;
        }
        return deleted;
    }

    private static void deleteTree(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteTree(c);

        f.delete();
    }
}
