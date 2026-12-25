package com.rr6.recomp;

import java.util.Locale;

/**
 * Pure-Java helpers to tell which graphics chip this is.
 *
 * Kept free of Android framework types so it can be unit-tested offline.
 */
public final class GpuSupport {
    public static final String KGSL_DEVICE_PATH = "/dev/kgsl-3d0";
    public static final String TURNIP_RELEASES_URL =
            "https://github.com/The412Banner/Banners-Turnip/releases";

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

    public static boolean isAdrenoDevice(boolean hasKgslNode, String renderer, String vendor) {
        return hasKgslNode || isAdrenoRenderer(renderer, vendor);
    }
}
