package com.rr6.recomp;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Keeps an Adreno graphics chip at its full clock while the game is in front.
 *
 * The driver keeps this for the whole device and beyond the end of the app, so it is taken back whenever the
 * game leaves the screen, and at the next start of the app should the game have crashed before that.
 */
final class GpuBoost {
    private static final String TAG = "RR6";
    private static final String PREFS = "rr6_gpu";
    private static final String WANTED = "boost";
    private static final String LEFT_ON = "left_on";
    private static final String CHIP = "/sys/class/kgsl/kgsl-3d0/";

    private static boolean active;
    private static int samples, clockSum, busySum;
    private static int clockMin = Integer.MAX_VALUE, clockMax;
    private static boolean unreadable;

    private GpuBoost() {
    }

    private static native int nativeSet(boolean on);

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean wanted(Context context) {
        return prefs(context).getBoolean(WANTED, false);
    }

    static void setWanted(Context context, boolean on) {
        prefs(context).edit().putBoolean(WANTED, on).apply();
    }

    /** The game came to the front (true) or left it. Returns a line for the log, or null. */
    static synchronized String gameInFront(Context context, boolean front) {
        boolean on = front && wanted(context);
        if (on == active) {
            return null;
        }
        if (on) {
            // Before it is switched on, and written at once: after a crash nobody else could tell.
            prefs(context).edit().putBoolean(LEFT_ON, true).commit();
        }
        int error = set(on);
        active = on && error == 0;
        if (!active && (error == 0 || on)) {
            prefs(context).edit().remove(LEFT_ON).commit();
        }
        return "[gpu boost] " + (on ? "on" : "off") + (error == 0 ? "" : ": refused, error " + error);
    }

    /** At the start of the app: takes back what a crash has left on. */
    static synchronized void cleanUp(Context context) {
        if (!active && prefs(context).getBoolean(LEFT_ON, false)) {
            Log.i(TAG, "[gpu boost] was left on; off: " + set(false));
            prefs(context).edit().remove(LEFT_ON).commit();
        }
    }

    private static int set(boolean on) {
        try {
            System.loadLibrary("rex_android_gpu_driver");
            return nativeSet(on);
        } catch (UnsatisfiedLinkError e) {
            Log.w(TAG, "No GPU boost", e);
            return -1;
        }
    }

    /** Twice a second; every ten seconds a line for the log about the chip's clock, otherwise null. */
    static String sample() {
        if (unreadable) {
            return null;
        }
        int clock = read("gpuclk") / 1000000;
        if (clock <= 0) {
            unreadable = true;
            return "[gpu clock] the device does not tell";
        }
        clockSum += clock;
        clockMin = Math.min(clockMin, clock);
        clockMax = Math.max(clockMax, clock);
        busySum += Math.max(read("gpu_busy_percentage"), 0);
        if (++samples < 20) {
            return null;
        }
        String line = "[gpu clock] " + clockSum / samples + " MHz (" + clockMin + " to " + clockMax + "), busy "
                + busySum / samples + " %, " + read("temp") / 1000 + " degrees";
        samples = clockSum = busySum = clockMax = 0;
        clockMin = Integer.MAX_VALUE;
        return line;
    }

    private static int read(String name) {
        try {
            String text = new String(Files.readAllBytes(new File(CHIP, name).toPath()),
                    StandardCharsets.US_ASCII).replaceAll("[^0-9].*", "").trim();
            return (int) Long.parseLong(text);
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }
}
