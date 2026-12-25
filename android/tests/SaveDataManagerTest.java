package com.rr6.recomp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Exporting and importing saves, on the computer. Started by test_saves.sh. */
public final class SaveDataManagerTest {
    private static final String PROFILE = "B13EBABEBABEBABE";

    public static void main(String[] args) throws Exception {
        File home = Files.createTempDirectory("saves").toFile();
        write(home, "rr6_recomp/" + PROFILE + "/save", "old");
        write(home, "rr6_recomp/cache/shaders", "cache");
        write(home, "rr6_recomp/logs/run.log", "log");
        ByteArrayOutputStream exported = new ByteArrayOutputStream();
        check(SaveDataManager.exportToZip(home, exported) == 1, "only the save is exported");
        check(SaveDataManager.placeImported(home) == null, "nothing to place yet");

        write(home, "rr6_recomp/" + PROFILE + "/save", "newer");
        check(SaveDataManager.importFromZip(new ByteArrayInputStream(exported.toByteArray()), home) == 1,
                "one file imported");
        check(read(home, "rr6_recomp/" + PROFILE + "/save").equals("newer"),
                "the running game's save is left alone");
        File before = SaveDataManager.placeImported(home);
        check(read(home, "rr6_recomp/" + PROFILE + "/save").equals("old"), "the import is in place");
        check(read(before, PROFILE + "/save").equals("newer"), "the save before is kept");
        check(read(home, "rr6_recomp/cache/shaders").equals("cache"), "the cache stays");
        check(SaveDataManager.placeImported(home) == null, "placed only once");

        refused(home, zip("driver.so", "x"), "a .zip without saves");
        refused(home, zip(PROFILE + "/../../../outside", "x"), "a path that leads outside");
        check(!new File(home, "outside").exists() && !new File(home.getParentFile(), "outside").exists(),
                "nothing written outside");
        check(SaveDataManager.placeImported(home) == null, "a refused import leaves nothing");
        XdvdfsExtractor.deleteRecursive(home);
        System.out.println("Saves: all right");
    }

    private static void refused(File home, byte[] zip, String what) {
        try {
            SaveDataManager.importFromZip(new ByteArrayInputStream(zip), home);
        } catch (IOException e) {
            return;
        }
        check(false, what + " is refused");
    }

    private static byte[] zip(String name, String text) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    private static void write(File folder, String name, String text) throws IOException {
        File file = new File(folder, name);
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File folder, String name) throws IOException {
        return new String(Files.readAllBytes(new File(folder, name).toPath()), StandardCharsets.UTF_8);
    }

    private static void check(boolean good, String what) {
        if (!good) {
            throw new AssertionError("Not so: " + what);
        }
    }
}
