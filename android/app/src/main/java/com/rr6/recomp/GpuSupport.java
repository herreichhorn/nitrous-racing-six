package com.rr6.recomp;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java helpers to tell which graphics chip this is.
 *
 * Kept free of Android framework types so it can be unit-tested offline.
 */
public final class GpuSupport {
    public static final String KGSL_DEVICE_PATH = "/dev/kgsl-3d0";
    public static final String TURNIP_RELEASES_URL =
            "https://github.com/StevenMXZ/Adreno-Tools-Drivers/releases";

    private GpuSupport() {
    }

    public static boolean isAdrenoRenderer(String renderer, String vendor) {
        if (renderer != null) {
            String r = renderer.toLowerCase(Locale.US);
            if (r.contains("adreno") || r.contains("freedreno") || r.contains("turnip")) {
                return true;
            }
        }
        if (vendor != null) {
            String v = vendor.toLowerCase(Locale.US);
            if (v.contains("qualcomm")) {
                return true;
            }
        }
        return false;
    }

    private static final Pattern ADRENO_MODEL =
            Pattern.compile("adreno\\D*(\\d{3})", Pattern.CASE_INSENSITIVE);

    /**
     * Whether the chip is known to be too slow for more than the original 720 lines. Measured: an Adreno 740 (AYN
     * Thor) draws 720p at a steady 60 frames per second and 1080p at 30 to 50, an Adreno 830 (AYN Odin 3) 1080p at a
     * steady 60. The line between them is an estimate; a chip whose name says nothing is not held back.
     */
    public static boolean onlyOriginalResolution(String renderer) {
        Matcher model = renderer == null ? null : ADRENO_MODEL.matcher(renderer);
        return model != null && model.find() && Integer.parseInt(model.group(1)) < 820;
    }

    public static boolean isAdrenoDevice(boolean hasKgslNode, String renderer, String vendor) {
        return hasKgslNode || isAdrenoRenderer(renderer, vendor);
    }
}
