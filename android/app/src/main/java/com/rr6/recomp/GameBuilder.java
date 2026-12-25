package com.rr6.recomp;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Makes the game's program from the player's own disc: translates default.xex
 * to C++ and compiles that, with the tools and the kit in this app. Nothing
 * made here may be passed on.
 *
 * The idea of running a compiler from the app's library folder is XDroid360's
 * (udarmolota, MIT); the kit is made by android/scripts/make_kit.py. Without
 * Android's classes, so that it can be tested on a computer
 * (android/tests/GameBuilderTest.java).
 */
final class GameBuilder {
    enum Step { TRANSLATE, COMPILE }

    interface Progress {
        /** fraction: of this step, below 0 = not known. */
        void onProgress(Step step, double fraction);
    }

    static final class CancelledException extends IOException {
        CancelledException() {
            super("Stopped.");
        }
    }

    /** The programs, and the libraries the game is linked to. */
    static final class Tools {
        final File translator;
        final List<String> compiler;
        final List<String> linker;
        final File libraries;

        Tools(File translator, List<String> compiler, List<String> linker, File libraries) {
            this.translator = translator;
            this.compiler = compiler;
            this.linker = linker;
            this.libraries = libraries;
        }

        /**
         * Android only runs programs that were installed as an app's libraries.
         * Compiler and linker are one program, told by the first word which to be.
         */
        static Tools inApp(File nativeLibraryDir) {
            String llvm = new File(nativeLibraryDir, "libllvm_tool.so").getPath();
            return new Tools(new File(nativeLibraryDir, "librexglue_tool.so"),
                    Arrays.asList(llvm, "clang"), Arrays.asList(llvm, "lld"), nativeLibraryDir);
        }
    }

    private static final String LIBRARY = "libmain.so";
    private static final String ID = "ID";

    private final Tools tools;
    private final File kit;
    private final File work;
    private final File log;
    private final int jobs;
    private final AtomicBoolean cancelled;
    private final Progress progress;

    private GameBuilder(Tools tools, File folder, File log, int jobs, AtomicBoolean cancelled,
                        Progress progress) {
        this.tools = tools;
        this.kit = new File(folder, "kit");
        this.work = new File(folder, "work");
        this.log = log;
        this.jobs = Math.max(1, jobs);
        this.cancelled = cancelled;
        this.progress = progress;
    }

    /** The library SDL loads, once built. */
    static File library(File programDir) {
        return new File(programDir, LIBRARY);
    }

    /** Whether the game was built by a kit like this one. */
    static boolean isBuilt(File programDir, String kitId) {
        try {
            File id = new File(programDir, ID);
            return library(programDir).isFile() && id.isFile() && kitId.trim().equals(
                    new String(Files.readAllBytes(id.toPath()), StandardCharsets.UTF_8).trim());
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Blocks until done. `folder` is for the kit and all that is only needed
     * while building; it is empty afterwards. The old program stays until the
     * new one is complete.
     */
    static void build(Tools tools, InputStream kitZip, File executable, File folder,
                      File programDir, File log, int jobs, AtomicBoolean cancelled,
                      Progress progress) throws IOException, InterruptedException {
        File parent = log.getParentFile();
        if (parent != null) {
            Files.createDirectories(parent.toPath());
        }
        Files.deleteIfExists(log.toPath());
        GameBuilder builder = new GameBuilder(tools, folder, log, jobs, cancelled, progress);
        delete(folder);
        try {
            builder.run(kitZip, executable, programDir);
            builder.note("Done.");
        } catch (IOException | InterruptedException | RuntimeException e) {
            builder.note("Failed: " + e);
            throw e;
        } finally {
            delete(folder);
        }
    }

    private void run(InputStream kitZip, File executable, File programDir)
            throws IOException, InterruptedException {
        long start = System.nanoTime();
        progress.onProgress(Step.TRANSLATE, -1);
        unpack(kitZip, kit);
        // The manifest looks for the game in ../game and writes to generated/default.
        File project = new File(work, "project");
        File temporary = new File(work, "tmp");
        Files.createDirectories(temporary.toPath());
        Files.createDirectories(project.toPath());
        Files.createDirectories(new File(work, "game").toPath());
        Files.createDirectories(new File(work, "objects").toPath());
        Files.copy(executable.toPath(), new File(work, "game/default.xex").toPath());
        String manifest = "rr6_recomp_manifest.toml";
        Files.copy(new File(kit, "project/" + manifest).toPath(),
                new File(project, manifest).toPath());
        note("Unpacked after " + seconds(start));

        int result = call(Arrays.asList(tools.translator.getPath(), "codegen", manifest), project);
        File generated = new File(project, "generated/default");
        if (result != 0 || !new File(generated, "sources.cmake").isFile()) {
            throw new IOException("Translating the game's program failed (" + result
                    + "). The log says why.");
        }
        note("Translated after " + seconds(start));

        compileAll(generated);
        note("Compiled after " + seconds(start));

        List<String> link = new ArrayList<>(tools.linker);
        for (String word : options("link")) {
            if (word.equals("@OBJECTS@")) {
                for (File object : sorted(new File(work, "objects"), ".o")) {
                    link.add(object.getPath());
                }
            } else {
                link.add(word);
            }
        }
        result = call(link, work);
        File built = new File(work, LIBRARY);
        if (result != 0 || !built.isFile()) {
            throw new IOException("Building the game failed at the last step (" + result
                    + "). The log says why.");
        }
        note("Linked after " + seconds(start));
        check();

        // The ID goes first and comes last: half a change never looks complete.
        Files.createDirectories(programDir.toPath());
        File id = new File(programDir, ID);
        Files.deleteIfExists(id.toPath());
        Files.move(built.toPath(), library(programDir).toPath(),
                StandardCopyOption.REPLACE_EXISTING);
        Files.copy(new File(kit, ID).toPath(), id.toPath());
    }

    // ---- Compiling ---------------------------------------------------------------------------------------

    private void compileAll(File generated) throws IOException, InterruptedException {
        progress.onProgress(Step.COMPILE, 0);
        List<String> common = options("compile");
        List<String> tables = options("compile-O0");
        String header = new File(work, "header.pch").getPath();
        List<String> command = compiler(common);
        Collections.addAll(command, "-x", "c++-header",
                new File(generated, "rr6_recomp_pch.h").getPath(), "-o", header);
        int result = call(command, work);
        if (result != 0) {
            throw compileError("its header", result);
        }

        List<File> sources = sorted(generated, ".cpp");
        sources.sort((a, b) -> Long.compare(b.length(), a.length()));  // the long ones first
        List<File> again = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(jobs);
        try {
            ExecutorCompletionService<Void> running = new ExecutorCompletionService<>(pool);
            for (File source : sources) {
                running.submit(() -> {
                    int status = compile(source, common, tables, header);
                    if (killed(status)) {
                        again.add(source);
                    } else if (status != 0) {
                        throw compileError(source.getName(), status);
                    }
                    return null;
                });
            }
            for (int done = 0; done < sources.size(); done++) {
                running.take().get();
                progress.onProgress(Step.COMPILE, (double) (done + 1 - again.size())
                        / (sources.size() + 1));
            }
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException) {
                throw (IOException) e.getCause();
            }
            throw new IOException(e.getCause());
        } finally {
            // Stops the others too: see call().
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }
        // Android stops programs when memory runs out: those once more, one at a time.
        for (File source : again) {
            note("Once more by itself: " + source.getName());
            int status = compile(source, common, tables, header);
            if (status != 0) {
                throw killed(status)
                        ? new IOException("There was not enough memory to build the game. "
                                + "Close other apps and try again.")
                        : compileError(source.getName(), status);
            }
        }
    }

    private int compile(File source, List<String> common, List<String> tables, String header)
            throws IOException, InterruptedException {
        // Large tables that only run once: optimising them costs minutes for nothing.
        boolean table = !source.getName().contains("_recomp.");
        List<String> command = compiler(table ? tables : common);
        if (!table) {
            Collections.addAll(command, "-include-pch", header);
        }
        Collections.addAll(command, "-c", source.getPath(), "-o",
                new File(work, "objects/" + source.getName() + ".o").getPath());
        return call(command, work);
    }

    private List<String> compiler(List<String> options) {
        List<String> command = new ArrayList<>(tools.compiler);
        command.addAll(options);
        return command;
    }

    private static boolean killed(int status) {
        return status == 137 || status == 9;  // SIGKILL
    }

    private static IOException compileError(String what, int status) {
        return new IOException("Building the game failed at " + what + " (" + status
                + "). The log says why.");
    }

    // ---- Programs and files ------------------------------------------------------------------------------

    /** Runs a program to its end; what it says goes to the log. */
    private int call(List<String> command, File directory)
            throws IOException, InterruptedException {
        check();
        File output = File.createTempFile("output", null, new File(work, "tmp"));
        ProcessBuilder builder = new ProcessBuilder(command).directory(directory)
                .redirectErrorStream(true)
                .redirectOutput(output);
        builder.environment().put("LD_LIBRARY_PATH", tools.libraries.getPath());
        builder.environment().put("TMPDIR", new File(work, "tmp").getPath());
        builder.environment().put("HOME", work.getPath());
        Process process = builder.start();
        try {
            process.getOutputStream().close();
            while (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
                check();
            }
            return process.exitValue();
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
            byte[] text = Files.readAllBytes(output.toPath());
            if (text.length > 0) {
                write(text);
            }
            Files.deleteIfExists(output.toPath());
        }
    }

    private void check() throws CancelledException {
        if (cancelled.get()) {
            throw new CancelledException();
        }
    }

    /** The kit's file of this name, one option per line, with this device's folders. */
    private List<String> options(String name) throws IOException {
        List<String> result = new ArrayList<>();
        for (String line : Files.readAllLines(new File(kit, name).toPath(),
                StandardCharsets.UTF_8)) {
            result.add(line.replace("@KIT@", kit.getPath()).replace("@WORK@", work.getPath())
                    .replace("@LIBS@", tools.libraries.getPath()));
        }
        return result;
    }

    private static List<File> sorted(File folder, String end) throws IOException {
        File[] files = folder.listFiles((dir, name) -> name.endsWith(end));
        if (files == null) {
            throw new IOException("Cannot read " + folder);
        }
        Arrays.sort(files);
        return new ArrayList<>(Arrays.asList(files));
    }

    private void unpack(InputStream zip, File target) throws IOException {
        String root = target.getCanonicalPath() + File.separator;
        byte[] buffer = new byte[64 * 1024];
        try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                check();
                File file = new File(target, entry.getName());
                if (!(file.getCanonicalPath() + File.separator).startsWith(root)) {
                    throw new IOException("The kit is damaged.");
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(file.toPath());
                    continue;
                }
                Files.createDirectories(file.getParentFile().toPath());
                try (OutputStream out = new FileOutputStream(file)) {
                    int n;
                    while ((n = in.read(buffer)) > 0) {
                        out.write(buffer, 0, n);
                    }
                }
            }
        }
    }

    private static String seconds(long start) {
        return (System.nanoTime() - start) / 1_000_000_000L + " s";
    }

    private void note(String text) {
        write((text + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private synchronized void write(byte[] text) {
        try {
            Files.write(log.toPath(), text, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            // Without a log then; the build does not depend on it.
        }
    }

    static void delete(File file) {
        File[] children = Files.isSymbolicLink(file.toPath()) ? null : file.listFiles();
        if (children != null) {
            for (File child : children) {
                delete(child);
            }
        }
        file.delete();
    }
}
