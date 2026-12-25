package com.rr6.recomp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;

/**
 * The app's own page before the game starts: what helps when it does not start.
 * All else, and these again, is in the game's menu (src/pause_menu.cpp).
 *
 * Each row is one key with a fixed list of values. A value in the file that is
 * not in the list is shown as it is and kept unless another one is chosen.
 */
public final class ConfigOverlayDialog {
    public interface DriverActions {
        void onPickTurnipZip();

        /** null = the device's own driver. */
        void onSelectDriver(String name);
    }

    public interface SaveActions {
        void onExportSaves();

        void onImportSaves();

        void onExportLog();
    }

    private static final class Option {
        final String key;
        final String title;
        final String hint;
        final boolean text;
        final String fallback;
        final String[] values;
        final String[] labels;

        Option(String key, String title, String hint, boolean text, String fallback,
               String[] values, String[] labels) {
            this.key = key;
            this.title = title;
            this.hint = hint;
            this.text = text;
            this.fallback = fallback;
            this.values = values;
            this.labels = labels;
        }
    }

    private static final String[] ON_OFF_VALUES = {"true", "false"};
    private static final String[] ON_OFF_LABELS = {"On", "Off"};

    // The fallbacks are the defaults of the SDK this app is built with.
    private static final Option[] OPTIONS = {
            new Option("log_level", "Log detail",
                    "Debug helps to find faults. The log is in files/home/rr6_recomp/logs.",
                    true, "info", new String[] {"info", "debug", "warn"},
                    new String[] {"Normal", "Debug", "Warnings only"}),
    };

    private static final String DEVICE_DRIVER = "from the device";

    private ConfigOverlayDialog() {
    }

    /** The device's own driver and every installed one; a tap selects. */
    static void chooseDriver(Activity activity, DriverActions actions, Runnable findOnline) {
        String current = TurnipDriverManager.activeName(activity.getFilesDir());
        List<String> drivers = TurnipDriverManager.list(activity.getFilesDir());
        String[] labels = new String[drivers.size() + 1];
        labels[0] = "The device's own driver";
        for (int i = 0; i < drivers.size(); i++) {
            labels[i + 1] = drivers.get(i);
        }
        // -1: in use, but not in the list.
        final int before = current == null ? 0
                : drivers.contains(current) ? drivers.indexOf(current) + 1 : -1;
        new AlertDialog.Builder(activity, R.style.AppDialog)
                .setTitle("Graphics driver (used from the next start)")
                .setSingleChoiceItems(labels, before, (dialog, which) -> {
                    dialog.dismiss();
                    if (which != before) {
                        actions.onSelectDriver(which == 0 ? null : drivers.get(which - 1));
                    }
                })
                .setPositiveButton("Install a .zip\u2026", (d, w) -> actions.onPickTurnipZip())
                .setNeutralButton("Find Turnip online", (d, w) -> findOnline.run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    static void openTurnipPage(Activity activity) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse(GpuSupport.TURNIP_RELEASES_URL)));
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(activity, GpuSupport.TURNIP_RELEASES_URL, Toast.LENGTH_LONG).show();
        }
    }

    /** The name of a picked file, or null. */
    static String fileName(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(
                uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            return cursor != null && cursor.moveToFirst() ? cursor.getString(0) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static void promptRestart(Activity activity, String title, String message,
                                     Runnable onRestart) {
        new AlertDialog.Builder(activity, R.style.AppDialog)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Restart", (d, w) -> onRestart.run())
                .setNegativeButton("Later", null)
                .show();
    }

    public static AlertDialog show(Activity activity, File homeDir, DriverActions driverActions,
                                   SaveActions saveActions, Runnable onDismiss) {
        ConfigStore store = ConfigStore.load(homeDir);
        Context themed = new ContextThemeWrapper(
                activity, R.style.AppDialog);
        AlertDialog[] holder = new AlertDialog[1];

        LinearLayout panel = new LinearLayout(themed);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(themed, 20), dp(themed, 4), dp(themed, 20), dp(themed, 8));

        Spinner[] spinners = new Spinner[OPTIONS.length];
        String[] loaded = new String[OPTIONS.length];
        for (int i = 0; i < OPTIONS.length; i++) {
            Option option = OPTIONS[i];
            loaded[i] = store.get(option.key, option.fallback);
            spinners[i] = makeSpinner(themed, option, loaded[i]);
            panel.addView(settingRow(themed, option.title, option.hint, spinners[i]));
        }

        String driver = TurnipDriverManager.activeName(activity.getFilesDir());
        panel.addView(header(themed, "GPU driver: " + (driver != null ? driver : DEVICE_DRIVER)));
        LinearLayout driverRow = buttonRow(themed);
        driverRow.addView(smallButton(themed, "Choose or install", 0xFF2C333A, v -> {
            holder[0].dismiss();
            chooseDriver(activity, driverActions, () -> openTurnipPage(activity));
        }));
        panel.addView(driverRow);

        panel.addView(header(themed, "Saves and log"));
        LinearLayout saveRow = buttonRow(themed);
        Button export = smallButton(themed, "Export (.zip)", 0xFF2C333A, v -> {
            holder[0].dismiss();
            saveActions.onExportSaves();
        });
        boolean hasSaves = SaveDataManager.hasSaveData(homeDir);
        export.setEnabled(hasSaves);
        export.setAlpha(hasSaves ? 1f : 0.45f);
        saveRow.addView(export);
        saveRow.addView(smallButton(themed, "Import (.zip)", 0xFF2C333A, v -> {
            holder[0].dismiss();
            saveActions.onImportSaves();
        }));
        saveRow.addView(smallButton(themed, "Save log (.zip)", 0xFF2C333A, v -> {
            holder[0].dismiss();
            saveActions.onExportLog();
        }));
        panel.addView(saveRow);

        ScrollView scroll = new ScrollView(themed);
        scroll.addView(panel);

        AlertDialog.Builder builder = new AlertDialog.Builder(
                activity, R.style.AppDialog)
                .setTitle("Settings (used from the next start)")
                .setView(scroll)
                .setNegativeButton("Close", null);
        builder.setPositiveButton("Save",
                (d, w) -> save(activity, homeDir, store, spinners, loaded));
        if (onDismiss != null) {
            builder.setOnDismissListener(d -> onDismiss.run());
        }
        holder[0] = builder.create();
        holder[0].show();
        return holder[0];
    }

    private static boolean save(Activity activity, File homeDir, ConfigStore store,
                                Spinner[] spinners, String[] loaded) {
        for (int i = 0; i < OPTIONS.length; i++) {
            int selected = spinners[i].getSelectedItemPosition();
            if (selected < 0 || selected >= OPTIONS[i].values.length) {
                continue;  // the value from the file that is not in the list
            }
            String value = OPTIONS[i].values[selected];
            if (value.equals(loaded[i])) {
                continue;
            }
            if (OPTIONS[i].text) {
                store.setText(OPTIONS[i].key, value);
            } else {
                store.set(OPTIONS[i].key, value);
            }
        }
        try {
            store.save(homeDir);
            Toast.makeText(activity, "Settings saved", Toast.LENGTH_SHORT).show();
            return true;
        } catch (Exception e) {
            Toast.makeText(activity, "Could not save: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private static Spinner makeSpinner(Context context, Option option, String current) {
        int selected = -1;
        for (int i = 0; i < option.values.length; i++) {
            if (option.values[i].equals(current)) {
                selected = i;
            }
        }
        String[] labels = option.labels;
        if (selected < 0) {
            labels = java.util.Arrays.copyOf(option.labels, option.labels.length + 1);
            selected = option.labels.length;
            labels[selected] = current;
        }
        Spinner spinner = new Spinner(context);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                context, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selected);
        spinner.setContentDescription(option.title);
        return spinner;
    }

    private static TextView header(Context context, String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(0xFF4FC3F7);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        view.setPadding(0, dp(context, 12), 0, dp(context, 4));
        return view;
    }

    private static LinearLayout buttonRow(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        return row;
    }

    private static View settingRow(Context context, String title, String hint, View control) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(context, 8), 0, dp(context, 8));

        LinearLayout text = new LinearLayout(context);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(0, 0, dp(context, 16), 0);
        text.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        titleView.setTypeface(titleView.getTypeface(), Typeface.BOLD);
        text.addView(titleView);

        TextView hintView = new TextView(context);
        hintView.setText(hint);
        hintView.setTextColor(0xB3FFFFFF);
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        text.addView(hintView);

        row.addView(text);
        row.addView(control);
        return row;
    }

    private static Button smallButton(Context context, String label, int color,
                                      View.OnClickListener onClick) {
        Button button = new Button(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        button.setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6));
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, 8));
        button.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4));
        button.setLayoutParams(params);
        button.setOnClickListener(onClick);
        return button;
    }

    private static int dp(Context context, int v) {
        return (int) (v * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
