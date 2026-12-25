package com.rr6.recomp;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Puts everything needed to look into a fault into one .zip: the game's logs,
 * the settings, the device and driver, why the app last ended (with the crash
 * report, from Android 12 on) and the app's own system log. No game files and
 * no saves.
 */
final class LogExporter {
    private static final long MAX_FILE_BYTES = 32L * 1024 * 1024;

    private LogExporter() {
    }

    static String defaultFilename() {
        return "nitrous-log-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                .format(new Date()) + ".zip";
    }

    static void export(Context context, File homeDir, OutputStream out) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            String driver = TurnipDriverManager.activeName(context.getFilesDir());
            text(zip, "device.txt", Build.MANUFACTURER + " " + Build.MODEL + "\nAndroid "
                    + Build.VERSION.RELEASE + " (" + Build.VERSION.SDK_INT + ")\n" + Build.HARDWARE
                    + "\nGPU driver: " + (driver == null ? "from the device" : driver) + "\n");
            file(zip, new File(homeDir, ConfigStore.FILE_NAME), ConfigStore.FILE_NAME);
            logs(zip, new File(homeDir, "rr6_recomp/logs"), "logs/");
            exits(context, zip);
            systemLog(zip);
        }
    }

    private static void logs(ZipOutputStream zip, File dir, String prefix) throws IOException {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File entry : files) {
            if (entry.isFile() && entry.length() <= MAX_FILE_BYTES) {
                file(zip, entry, prefix + entry.getName());
            }
        }
    }

    private static void exits(Context context, ZipOutputStream zip) throws IOException {
        if (Build.VERSION.SDK_INT < 30) {
            return;
        }
        ActivityManager manager =
                (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        List<ApplicationExitInfo> infos = manager.getHistoricalProcessExitReasons(null, 0, 5);
        StringBuilder summary = new StringBuilder();
        for (int i = 0; i < infos.size(); i++) {
            ApplicationExitInfo info = infos.get(i);
            summary.append(new Date(info.getTimestamp())).append("  ").append(info).append('\n');
            try (InputStream trace = info.getTraceInputStream()) {
                if (trace != null) {
                    zip.putNextEntry(new ZipEntry("crash-" + i + (info.getReason()
                            == ApplicationExitInfo.REASON_CRASH_NATIVE ? ".pb" : ".txt")));
                    copy(trace, zip);
                    zip.closeEntry();
                }
            }
        }
        text(zip, "exits.txt", summary.toString());
    }

    private static void systemLog(ZipOutputStream zip) throws IOException {
        Process process = new ProcessBuilder("logcat", "-d", "-v", "time")
                .redirectErrorStream(true).start();
        zip.putNextEntry(new ZipEntry("logcat.txt"));
        try (InputStream in = process.getInputStream()) {
            copy(in, zip);
        }
        zip.closeEntry();
    }

    private static void file(ZipOutputStream zip, File file, String name) throws IOException {
        if (file.isFile()) {
            zip.putNextEntry(new ZipEntry(name));
            Files.copy(file.toPath(), zip);
            zip.closeEntry();
        }
    }

    private static void text(ZipOutputStream zip, String name, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
    }
}
