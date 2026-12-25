package com.rr6.recomp;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Installs custom ARM64 Vulkan drivers (Mesa Turnip .zip packages) in
 * app-private storage and selects the one to use. All installed drivers are
 * kept in drivers/library/<name>; the one in use is copied to drivers/turnip,
 * where the game looks for it. No Android types, so it can be tested on a
 * computer.
 */
public final class TurnipDriverManager {
    public static final String TURNIP_REL_DIR = "drivers/turnip";
    public static final String TURNIP_LIB = "libvulkan_freedreno.so";
    private static final String LIBRARY_REL_DIR = "drivers/library";
    private static final String NAME_FILE = "name.txt";

    private TurnipDriverManager() {
    }

    public static File driverFile(File privateFilesDir) {
        return new File(new File(privateFilesDir, TURNIP_REL_DIR), TURNIP_LIB);
    }

    public static boolean isInstalled(File privateFilesDir) {
        File lib = driverFile(privateFilesDir);
        return lib.isFile() && isUsableVulkanDriver(lib);
    }

    /** Back to the device's own driver. The installed ones stay in the list. */
    public static boolean remove(File privateFilesDir) {
        File lib = driverFile(privateFilesDir);
        new File(lib.getParentFile(), NAME_FILE).delete();
        return !lib.exists() || lib.delete();
    }

    /** The names of the installed drivers, in alphabetical order. */
    public static List<String> list(File privateFilesDir) {
        List<String> names = new ArrayList<>();
        File[] entries = new File(privateFilesDir, LIBRARY_REL_DIR).listFiles();
        if (entries != null) {
            for (File entry : entries) {
                if (isUsableVulkanDriver(new File(entry, TURNIP_LIB))) {
                    names.add(entry.getName());
                }
            }
        }
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    /** The driver in use, or null for the device's own. */
    public static String activeName(File privateFilesDir) {
        if (!isInstalled(privateFilesDir)) {
            return null;
        }
        File name = new File(driverFile(privateFilesDir).getParentFile(), NAME_FILE);
        try {
            String text = new String(Files.readAllBytes(name.toPath()), StandardCharsets.UTF_8);
            return text.trim().isEmpty() ? "Turnip" : text.trim();
        } catch (IOException e) {
            return "Turnip";
        }
    }

    /** Uses an installed driver from the next start on; null = the device's own. */
    public static void select(File privateFilesDir, String name) throws IOException {
        if (name == null) {
            if (!remove(privateFilesDir)) {
                throw new IOException("Could not remove the driver.");
            }
            return;
        }
        File source = new File(new File(new File(privateFilesDir, LIBRARY_REL_DIR), name),
                TURNIP_LIB);
        if (!isUsableVulkanDriver(source)) {
            throw new IOException("This driver is no longer there: " + name);
        }
        File target = driverFile(privateFilesDir);
        File dir = target.getParentFile();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Could not create driver directory: " + dir);
        }
        // A new file in its place: the running game may still have the old one open.
        File tmp = new File(dir, TURNIP_LIB + ".tmp");
        Files.copy(source.toPath(), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        Files.write(new File(dir, NAME_FILE).toPath(), name.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Installs the ARM64 Vulkan driver in a .zip, adds it to the list and
     * selects it. Prefers an entry named libvulkan_freedreno.so over other .so
     * files. The name comes from the package's meta.json, else from the file.
     */
    public static String installFromZip(InputStream zipStream, File privateFilesDir,
                                        String fileName) throws IOException {
        File library = new File(privateFilesDir, LIBRARY_REL_DIR);
        if (!library.isDirectory() && !library.mkdirs()) {
            throw new IOException("Could not create driver directory: " + library);
        }
        File tmp = new File(library, "install.tmp");
        File candidate = new File(library, "candidate.tmp");
        boolean found = false;
        boolean foundPreferred = false;
        String metaName = null;
        try {
            try (ZipInputStream zis = new ZipInputStream(zipStream)) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    String name = entry.getName();
                    String base = name.substring(name.lastIndexOf('/') + 1);
                    if (entry.isDirectory()) {
                        continue;
                    }
                    if (base.equals("meta.json")) {
                        metaName = nameFromMeta(readText(zis, 64 * 1024));
                        continue;
                    }
                    boolean preferred = base.equals(TURNIP_LIB);
                    boolean isSo = base.toLowerCase(Locale.US).endsWith(".so");
                    if (foundPreferred || !(preferred || (isSo && !found))) {
                        continue;
                    }
                    Files.copy(zis, candidate.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    if (isUsableVulkanDriver(candidate)) {
                        Files.move(candidate.toPath(), tmp.toPath(),
                                StandardCopyOption.REPLACE_EXISTING);
                        found = true;
                        foundPreferred = preferred;
                    }
                }
            }
            if (!found) {
                throw new IOException(
                        "No valid ARM64 Vulkan driver (.so) found in the selected .zip.");
            }
            String name = cleanName(metaName);
            if (name.isEmpty() && fileName != null) {
                name = cleanName(fileName.replaceAll("(?i)\\.zip$", ""));
            }
            if (name.isEmpty()) {
                name = "Turnip";
            }
            File dir = new File(library, name);
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IOException("Could not create driver directory: " + dir);
            }
            Files.move(tmp.toPath(), new File(dir, TURNIP_LIB).toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
            select(privateFilesDir, name);
            return name;
        } finally {
            tmp.delete();
            candidate.delete();
        }
    }

    private static String readText(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while (out.size() < limit && (n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String nameFromMeta(String json) {
        Matcher matcher = Pattern.compile("\"name\"\\s*:\\s*\"([^\"\\\\]+)\"").matcher(json);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** What can be a folder name: no separators, no leading dot, not too long. */
    private static String cleanName(String name) {
        if (name == null) {
            return "";
        }
        String clean = name.replaceAll("[^A-Za-z0-9 ._+()-]", "_").trim();
        clean = clean.replaceAll("^[. ]+", "");
        return clean.length() > 60 ? clean.substring(0, 60).trim() : clean;
    }

    /** Validates ELF64, little-endian, EM_AARCH64 (183). */
    public static boolean isUsableVulkanDriver(File so) {
        if (so == null || !so.isFile()) {
            return false;
        }
        try (RandomAccessFile raf = new RandomAccessFile(so, "r")) {
            if (raf.length() < 64) {
                return false;
            }
            byte[] hdr = new byte[64];
            raf.readFully(hdr);
            if (!(hdr[0] == 0x7F && hdr[1] == 'E' && hdr[2] == 'L' && hdr[3] == 'F')) {
                return false;
            }
            if (hdr[4] != 2 || hdr[5] != 1) {
                return false; // ELF64, little-endian
            }
            int machine = (hdr[18] & 0xFF) | ((hdr[19] & 0xFF) << 8);
            return machine == 183; // EM_AARCH64
        } catch (Exception e) {
            return false;
        }
    }
}
