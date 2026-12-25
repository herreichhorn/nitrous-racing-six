package com.rr6.recomp;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Pure-Java manager for exporting and importing Ridge Racer 6 save data
 * (ReXGlue user_data_root under files/home/rr6_recomp/, excluding caches).
 */
public final class SaveDataManager {
    private static final String APP_DIR_NAME = "rr6_recomp";
    private static final String[] EXCLUDED_TOP_DIRS = {"cache", "cache_partition", "logs"};

    private SaveDataManager() {
    }

    public static File saveRoot(File homeDir) {
        return new File(homeDir, APP_DIR_NAME);
    }

    public static String defaultBackupFilename() {
        return "nitrous-saves-" + stamp() + ".zip";
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
    }

    public static boolean hasSaveData(File homeDir) {
        File root = saveRoot(homeDir);
        return countSaveFiles(root, root) > 0;
    }

    /**
     * Exports all save/profile files under homeDir/rr6_recomp/ (excluding cache
     * directories) to a zip stream. Returns the number of files written.
     */
    public static int exportToZip(File homeDir, OutputStream out) throws IOException {
        File root = saveRoot(homeDir);
        if (!root.isDirectory()) {
            throw new IOException("No save data found.");
        }
        int[] count = {0};
        byte[] buf = new byte[64 * 1024];
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            zipRecursive(root, root, zos, buf, count);
        }
        if (count[0] == 0) {
            throw new IOException("No save data found.");
        }
        return count[0];
    }

    /** The folder an imported .zip waits in until the game starts (placeImported). */
    private static File importFolder(File homeDir) {
        return new File(homeDir, APP_DIR_NAME + "-import");
    }

    /**
     * Unpacks saves beside the current ones, which the game may be using: they
     * take their place when it starts next. Returns the number of files.
     */
    public static int importFromZip(InputStream in, File homeDir) throws IOException {
        File folder = importFolder(homeDir);
        File unpacked = new File(homeDir, folder.getName() + ".part");
        XdvdfsExtractor.deleteRecursive(unpacked);
        if (!unpacked.mkdirs()) {
            throw new IOException("Could not create " + unpacked);
        }
        try {
            int count = unpack(in, unpacked);
            boolean profile = false;
            for (File entry : children(unpacked)) {
                profile |= isProfile(entry);
            }
            if (!profile) {
                throw new IOException("There are no saves of this game in that file.");
            }
            XdvdfsExtractor.deleteRecursive(folder);
            if (!unpacked.renameTo(folder)) {
                throw new IOException("Could not create " + folder);
            }
            return count;
        } finally {
            XdvdfsExtractor.deleteRecursive(unpacked);
        }
    }

    /**
     * Puts imported saves in place. Only before the game starts. The ones that
     * were there are kept beside them. Returns the folder with those, or null
     * if there was nothing to import.
     */
    public static File placeImported(File homeDir) throws IOException {
        File folder = importFolder(homeDir);
        if (!folder.isDirectory()) {
            return null;
        }
        File root = saveRoot(homeDir);
        File before = new File(homeDir, APP_DIR_NAME + "-before-import-" + stamp());
        Files.createDirectories(root.toPath());
        Files.createDirectories(before.toPath());
        for (File entry : children(folder)) {
            if (!isProfile(entry) && !entry.getName().equals("achievements")) {
                continue;
            }
            File place = new File(root, entry.getName());
            if (place.exists()) {
                Files.move(place.toPath(), new File(before, entry.getName()).toPath());
            }
            Files.move(entry.toPath(), place.toPath());
        }
        XdvdfsExtractor.deleteRecursive(folder);
        return before;
    }

    /** A profile's folder has its id as name: 16 hexadecimal digits. */
    private static boolean isProfile(File entry) {
        return entry.isDirectory() && entry.getName().matches("[0-9A-Fa-f]{16}");
    }

    private static File[] children(File folder) throws IOException {
        File[] files = folder.listFiles();
        if (files == null) {
            throw new IOException("Cannot read " + folder);
        }
        return files;
    }

    private static int unpack(InputStream in, File root) throws IOException {
        String canonicalRoot = root.getCanonicalPath() + File.separator;
        int count = 0;
        try (ZipInputStream zis = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                File dest = new File(root, entry.getName().replace('\\', '/'));
                if (!dest.getCanonicalPath().startsWith(canonicalRoot)) {
                    throw new IOException("Unsafe zip entry: " + entry.getName());
                }
                Files.createDirectories(dest.getParentFile().toPath());
                Files.copy(zis, dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                count++;
            }
        }
        return count;
    }

    private static int countSaveFiles(File root, File dir) {
        if (!dir.isDirectory()) {
            return 0;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return 0;
        }
        int total = 0;
        for (File child : children) {
            if (dir.equals(root) && isExcludedTopDir(child.getName())) {
                continue;
            }
            if (child.isDirectory()) {
                total += countSaveFiles(root, child);
            } else if (child.isFile()) {
                total++;
            }
        }
        return total;
    }

    private static void zipRecursive(File root, File dir, ZipOutputStream zos,
                                     byte[] buf, int[] count) throws IOException {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        String rootPath = root.getAbsolutePath();
        for (File child : children) {
            if (dir.equals(root) && isExcludedTopDir(child.getName())) {
                continue;
            }
            if (child.isDirectory()) {
                zipRecursive(root, child, zos, buf, count);
            } else if (child.isFile()) {
                String rel = child.getAbsolutePath().substring(rootPath.length() + 1)
                        .replace(File.separatorChar, '/');
                zos.putNextEntry(new ZipEntry(rel));
                try (FileInputStream fis = new FileInputStream(child)) {
                    int n;
                    while ((n = fis.read(buf)) > 0) {
                        zos.write(buf, 0, n);
                    }
                }
                zos.closeEntry();
                count[0]++;
            }
        }
    }

    private static boolean isExcludedTopDir(String name) {
        for (String excluded : EXCLUDED_TOP_DIRS) {
            if (excluded.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }
}
