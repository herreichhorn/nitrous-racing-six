package com.rr6.recomp;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reader/writer for files/home/rr6_recomp.toml, the settings file of the game.
 *
 * Only the top-level "key = value" lines of the changed keys are touched;
 * comments, tables and every other key stay as they are. No Android types, so
 * it can be tested on a computer.
 */
public final class ConfigStore {
    public static final String FILE_NAME = "rr6_recomp.toml";

    private final List<String> lines = new ArrayList<>();
    private final Map<String, String> changes = new LinkedHashMap<>();

    private ConfigStore() {
    }

    public static ConfigStore load(File homeDir) {
        ConfigStore store = new ConfigStore();
        File file = new File(homeDir, FILE_NAME);
        if (file.isFile()) {
            try {
                String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                for (String line : text.split("\r?\n", -1)) {
                    store.lines.add(line);
                }
                // split() keeps an empty last element for the final newline.
                if (!store.lines.isEmpty() && store.lines.get(store.lines.size() - 1).isEmpty()) {
                    store.lines.remove(store.lines.size() - 1);
                }
            } catch (IOException ignored) {
                store.lines.clear();
            }
        }
        return store;
    }

    /** The value of a top-level key without quotes, or fallback. */
    public String get(String key, String fallback) {
        String changed = changes.get(key);
        if (changed != null) {
            return unquote(changed);
        }
        int index = find(key);
        return index < 0 ? fallback : unquote(valuePart(lines.get(index)));
    }

    /** Sets a number or true/false. */
    public void set(String key, String value) {
        changes.put(key, value);
    }

    /** Sets a text value. */
    public void setText(String key, String value) {
        changes.put(key, '"' + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"');
    }

    public void save(File homeDir) throws IOException {
        for (Map.Entry<String, String> change : changes.entrySet()) {
            String line = change.getKey() + " = " + change.getValue();
            int index = find(change.getKey());
            if (index >= 0) {
                String comment = commentPart(lines.get(index));
                lines.set(index, comment.isEmpty() ? line : line + "  " + comment);
            } else {
                // Before the first table: a key after it would belong to that table.
                lines.add(endOfTopLevel(), line);
            }
        }
        changes.clear();

        if (!homeDir.isDirectory() && !homeDir.mkdirs()) {
            throw new IOException("Could not create " + homeDir);
        }
        File file = new File(homeDir, FILE_NAME);
        File tmp = new File(homeDir, FILE_NAME + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write((String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!tmp.renameTo(file)) {
            if (!file.delete() || !tmp.renameTo(file)) {
                throw new IOException("Could not replace " + file);
            }
        }
    }

    private int endOfTopLevel() {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).trim().startsWith("[")) {
                return i;
            }
        }
        return lines.size();
    }

    private int find(String key) {
        int end = endOfTopLevel();
        for (int i = 0; i < end; i++) {
            String line = lines.get(i).trim();
            int eq = line.indexOf('=');
            if (!line.startsWith("#") && eq > 0 && line.substring(0, eq).trim().equals(key)) {
                return i;
            }
        }
        return -1;
    }

    /** Where a comment starts after the value, outside quotes; or the length. */
    private static int commentStart(String line) {
        boolean quoted = false;
        for (int i = line.indexOf('=') + 1; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && quoted) {
                i++;
            } else if (c == '"') {
                quoted = !quoted;
            } else if (c == '#' && !quoted) {
                return i;
            }
        }
        return line.length();
    }

    private static String valuePart(String line) {
        return line.substring(line.indexOf('=') + 1, commentStart(line)).trim();
    }

    private static String commentPart(String line) {
        return line.substring(commentStart(line)).trim();
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
        }
        return value;
    }
}
