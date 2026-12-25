package com.rr6.recomp;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.opengl.GLES20;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLContext;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.egl.EGLSurface;

import java.io.File;
import java.io.FileInputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Entry activity that checks whether Ridge Racer 6 game files are already
 * present under files/game. If ready, it immediately hands off to
 * Rr6Activity. Otherwise it lets the user pick their Xbox 360 .iso
 * via Storage Access Framework and extracts it on-device.
 */
public final class LauncherActivity extends Activity {
    private static final String TAG = "RR6";
    private static final int REQ_PICK_ISO = 1001;
    private static final int REQ_PICK_TURNIP = 1002;
    private static final int REQ_EXPORT_SAVES = 1003;
    private static final int REQ_IMPORT_SAVES = 1004;
    private static final int REQ_EXPORT_LOG = 1005;
    /** Set while the game starts; still set at the next start if it crashed. */
    private static final String PREF_START_PENDING = "start_pending";
    private static final String PREFS_NAME = "rr6_launcher";
    private static final double NEEDED_GB = 6.6;
    /** For building the game after its files are there. */
    private static final long FREE_SPACE_HEADROOM_BYTES = 512L * 1024 * 1024;
    private static final long MEMORY_PER_COMPILER = 900L * 1024 * 1024;
    public static final String EXTRA_REIMPORT = "reimport";

    private File baseDir;
    private File gameDir;
    private File stagingDir;

    private enum Screen { WELCOME, WORKING, FAILED, RESCUE }

    private Screen screen = Screen.WELCOME;
    private SetupPainter painter;
    private View page;
    private FrameLayout root;
    private LinearLayout buttons;
    private float unit = 1;  // pixels per point of the page
    private String unsupportedGpu;  // null = an Adreno
    private String error = "";
    private double copied = -1;     // share of the game files; negative = still looking at the disc
    private String copiedText = "";
    private boolean withCopy;
    private GameBuilder.Step buildStep;  // null = not yet that far
    private double built = -1;

    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private volatile boolean extracting = false;
    private Thread workerThread;
    private boolean resumed;
    private boolean startWhenResumed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        GpuBoost.cleanUp(this);

        baseDir = getExternalFilesDir(null);
        if (baseDir == null) {
            baseDir = getFilesDir();
        }
        gameDir = new File(baseDir, "game");
        stagingDir = new File(baseDir, "game.tmp");

        boolean forceReimport = getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_REIMPORT, false);

        // Re-entry via the launcher icon while the game is already running
        // in this process (e.g. after pressing Home): do not launch a
        // second Rr6Activity (that restarts the engine). Finish
        // so the running game's task/activity comes back to the front.
        if (!forceReimport && Rr6Activity.gameRunning) {
            finish();
            return;
        }

        if (!forceReimport && onlyBuildMissing()) {
            // The app was updated: nothing to ask, only the program is out of date.
            buildPage();
            startBuild();
            return;
        }
        if (!forceReimport && XdvdfsExtractor.isGameInstalled(gameDir)) {
            if (!prefs(this).getBoolean(PREF_START_PENDING, false)) {
                launchGame();
                return;
            }
            // Straight into the game again could end in the same crash, with no
            // way to the driver and the settings.
            buildPage();
            show(Screen.RESCUE);
            return;
        }

        // Clean up any partial extraction from a previous interrupted run.
        XdvdfsExtractor.deleteRecursive(stagingDir);

        buildPage();
        show(Screen.WELCOME);
    }

    private static SharedPreferences prefs(android.content.Context context) {
        return context.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
    }

    // ---- The game's program, made on this device (GameBuilder) ----------------------------------------------

    /** In the app's own storage: Android loads no program from the shared one. */
    static File programDir(android.content.Context context) {
        return new File(context.getFilesDir(), "program");
    }

    private static String kitId(android.content.Context context) {
        try (java.io.InputStream in = context.getAssets().open("kit.id")) {
            byte[] text = new byte[128];
            int length = in.read(text);
            return new String(text, 0, Math.max(0, length),
                    java.nio.charset.StandardCharsets.UTF_8).trim();
        } catch (java.io.IOException e) {
            Log.e(TAG, "No kit in this app", e);
            return "";
        }
    }

    static boolean isGameBuilt(android.content.Context context) {
        return GameBuilder.isBuilt(programDir(context), kitId(context));
    }

    private boolean onlyBuildMissing() {
        return XdvdfsExtractor.isGameInstalled(gameDir) && !isGameBuilt(this);
    }

    /** One compiler for each core, but no more than fit into memory. */
    private int compilersAtOnce() {
        android.app.ActivityManager.MemoryInfo memory =
                new android.app.ActivityManager.MemoryInfo();
        getSystemService(android.app.ActivityManager.class).getMemoryInfo(memory);
        long fitting = (memory.availMem - memory.threshold) / MEMORY_PER_COMPILER;
        return (int) Math.max(1, Math.min(Runtime.getRuntime().availableProcessors(), fitting));
    }

    private void startBuild() {
        if (extracting) {
            return;
        }
        beginWork(false);
        workerThread = new Thread(this::runBuild, "game-build");
        workerThread.start();
    }

    private void runBuild() {
        File log = new File(baseDir, "home/rr6_recomp/logs/build.log");
        try (java.io.InputStream kit = getAssets().open("kit.zip")) {
            int jobs = compilersAtOnce();
            Log.i(TAG, "Building the game with " + jobs + " compilers at once");
            GameBuilder.build(
                    GameBuilder.Tools.inApp(new File(getApplicationInfo().nativeLibraryDir)),
                    kit, new File(gameDir, "default.xex"), new File(getFilesDir(), "build"),
                    programDir(this), log, jobs, cancelled,
                    (step, fraction) -> runOnUiThread(() -> {
                        buildStep = step;
                        built = fraction;
                        if (!cancelled.get()) {
                            updatePage();
                        }
                    }));
            runOnUiThread(() -> {
                finishExtractionUi();
                launchGame();
            });
        } catch (GameBuilder.CancelledException e) {
            Log.i(TAG, "Building cancelled by user");
            runOnUiThread(() -> {
                finishExtractionUi();
                show(Screen.WELCOME);
            });
        } catch (Exception e) {
            Log.e(TAG, "Building the game failed", e);
            String text = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            runOnUiThread(() -> {
                finishExtractionUi();
                error = text;
                show(Screen.FAILED);
            });
        }
    }

    /** The game has been running for a while, or was left on purpose. */
    static void markStarted(android.content.Context context) {
        prefs(context).edit().putBoolean(PREF_START_PENDING, false).commit();
    }

    /**
     * Queries GL_RENDERER and GL_VENDOR via a tiny offscreen EGL pbuffer so GPU
     * detection works even if /dev/kgsl-3d0 is hidden by SELinux or absent.
     */
    static String[] queryEglGpuInfo() {
        String[] result = new String[] { null, null };
        EGL10 egl = null;
        EGLDisplay display = EGL10.EGL_NO_DISPLAY;
        EGLSurface surface = EGL10.EGL_NO_SURFACE;
        EGLContext context = EGL10.EGL_NO_CONTEXT;
        try {
            egl = (EGL10) EGLContext.getEGL();
            display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY);
            if (display == EGL10.EGL_NO_DISPLAY || !egl.eglInitialize(display, new int[2])) {
                return result;
            }
            int[] configAttribs = {
                    EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT,
                    EGL10.EGL_RENDERABLE_TYPE, 4, // EGL_OPENGL_ES2_BIT
                    EGL10.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] numConfigs = new int[1];
            if (!egl.eglChooseConfig(display, configAttribs, configs, 1, numConfigs)
                    || numConfigs[0] <= 0) {
                return result;
            }
            int[] ctxAttribs = { 0x3098 /* EGL_CONTEXT_CLIENT_VERSION */, 2, EGL10.EGL_NONE };
            context = egl.eglCreateContext(display, configs[0], EGL10.EGL_NO_CONTEXT, ctxAttribs);
            int[] surfAttribs = { EGL10.EGL_WIDTH, 1, EGL10.EGL_HEIGHT, 1, EGL10.EGL_NONE };
            surface = egl.eglCreatePbufferSurface(display, configs[0], surfAttribs);
            if (context != EGL10.EGL_NO_CONTEXT && surface != EGL10.EGL_NO_SURFACE
                    && egl.eglMakeCurrent(display, surface, surface, context)) {
                result[0] = GLES20.glGetString(GLES20.GL_RENDERER);
                result[1] = GLES20.glGetString(GLES20.GL_VENDOR);
            }
        } catch (Throwable t) {
            Log.w(TAG, "EGL GPU query failed", t);
        } finally {
            if (egl != null && display != EGL10.EGL_NO_DISPLAY) {
                egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE,
                        EGL10.EGL_NO_CONTEXT);
                if (surface != EGL10.EGL_NO_SURFACE) {
                    egl.eglDestroySurface(display, surface);
                }
                if (context != EGL10.EGL_NO_CONTEXT) {
                    egl.eglDestroyContext(display, context);
                }
                egl.eglTerminate(display);
            }
        }
        return result;
    }

    // ---- The page, in the design of the Mac app ------------------------------------------------------------

    private void buildPage() {
        boolean kgsl = new File(GpuSupport.KGSL_DEVICE_PATH).exists();
        String[] gpu = kgsl ? new String[] {null, null} : queryEglGpuInfo();
        if (!GpuSupport.isAdrenoDevice(kgsl, gpu[0], gpu[1])) {
            unsupportedGpu = gpu[0] == null ? "Unknown chip" : gpu[0].trim();
        }
        painter = new SetupPainter(Typeface.create(Typeface.DEFAULT, 600, false));
        page = new View(this) {
            @Override
            protected void onDraw(Canvas canvas) {
                painter.draw(canvas, getWidth(), getHeight());
            }

            @Override
            protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
                unit = SetupPainter.unit(width, height);
                // Not from inside the layout pass.
                post(LauncherActivity.this::updateButtons);
            }
        };
        root = new FrameLayout(this);
        root.setBackgroundColor(SetupPainter.INK);
        root.addView(page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(buttons);
        setContentView(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void show(Screen next) {
        screen = next;
        updatePage();
        updateButtons();
    }

    /** The texts and the lines. */
    private void updatePage() {
        String driver = TurnipDriverManager.activeName(getFilesDir());
        List<SetupPainter.Line> lines = new ArrayList<>();
        SetupPainter.Line gpu = unsupportedGpu != null
                ? new SetupPainter.Line("Graphics driver", unsupportedGpu
                        + ": only Qualcomm's Adreno chips are supported so far, it may not work",
                        SetupPainter.State.PROBLEM)
                : driver != null
                ? new SetupPainter.Line("Graphics driver", driver, SetupPainter.State.DONE)
                : new SetupPainter.Line("Graphics driver",
                        "The device's own. A Turnip driver (.zip) can be faster; also possible later",
                        SetupPainter.State.OPEN);
        switch (screen) {
            case WELCOME:
                painter.heading = "Nitrous Racing Six";
                painter.message = "This app makes the game from your own disc of Ridge Racer 6 (USA). "
                        + "That takes a few minutes and happens only once. Afterwards the app starts "
                        + "the game right away.";
                lines.add(gpu);
                if (onlyBuildMissing()) {
                    painter.message = "The game files are there. The app now has to build your game "
                            + "once; your saves and settings stay as they are.";
                    lines.add(new SetupPainter.Line("Game files", "Already there",
                            SetupPainter.State.DONE));
                    break;
                }
                lines.add(new SetupPainter.Line("Disc image", "An .iso file. It stays as it is.",
                        SetupPainter.State.OPEN));
                double free = new StatFs(baseDir.getAbsolutePath()).getAvailableBytes() / 1e9;
                lines.add(new SetupPainter.Line("Free space", String.format(Locale.US,
                        "%.0f GB free, about 7 GB needed", Math.floor(free)),
                        free / 1.073741824 >= NEEDED_GB ? SetupPainter.State.DONE
                                : SetupPainter.State.PROBLEM));
                break;
            case WORKING:
                painter.heading = "Making your game";
                painter.message = "Leave the app open. The game starts by itself when it is ready.";
                boolean copying = withCopy && buildStep == null;
                if (withCopy) {
                    lines.add(new SetupPainter.Line("Copy the game files",
                            !copying ? "Done" : copied >= 0 ? copiedText
                                    : "Checking your disc image",
                            copying ? SetupPainter.State.BUSY : SetupPainter.State.DONE, copied));
                }
                boolean compiling = buildStep == GameBuilder.Step.COMPILE;
                lines.add(new SetupPainter.Line("Translate the game's program",
                        "From the Xbox 360's processor to C++",
                        copying ? SetupPainter.State.OPEN
                                : compiling ? SetupPainter.State.DONE : SetupPainter.State.BUSY,
                        -1));
                lines.add(new SetupPainter.Line("Build it for your device",
                        "With the compiler in this app, using all cores",
                        compiling ? SetupPainter.State.BUSY : SetupPainter.State.OPEN, built));
                break;
            case FAILED:
                painter.heading = "That did not work";
                painter.message = error;
                break;
            case RESCUE:
                painter.heading = "Nitrous Racing Six";
                painter.message = "The game ended soon after its last start. If it crashed, try "
                        + "another graphics driver. You can also save the log, it says what happened.";
                lines.add(gpu);
                lines.add(new SetupPainter.Line("Game files", "Already there",
                        SetupPainter.State.DONE));
                break;
        }
        painter.lines = lines;
        page.setContentDescription(painter.heading + ". " + painter.message);
        page.invalidate();
    }

    private void updateButtons() {
        buttons.removeAllViews();
        switch (screen) {
            case WELCOME:
                addButton("Settings", false, v -> openSettings());
                addButton("Graphics driver\u2026", false, v -> chooseDriver());
                if (XdvdfsExtractor.isGameInstalled(gameDir) && isGameBuilt(this)) {
                    addButton("Play", false, v -> launchGame());
                }
                addButton("Choose disc image\u2026", !onlyBuildMissing(), v -> askForFile(this, REQ_PICK_ISO));
                if (onlyBuildMissing()) {
                    addButton("Build the game", true, v -> startBuild());
                }
                break;
            case WORKING:
                addButton("Cancel", false, v -> {
                    cancelled.set(true);
                    v.setEnabled(false);
                    painter.message = "Stopping\u2026";
                    page.invalidate();
                });
                break;
            case FAILED:
                addButton("Save the log", false, v -> saveLogAs());
                addButton("Back", true, v -> show(Screen.WELCOME));
                break;
            case RESCUE:
                addButton("Save the log", false, v -> saveLogAs());
                addButton("Settings", false, v -> openSettings());
                addButton("Graphics driver\u2026", false, v -> chooseDriver());
                addButton("Start the game", true, v -> launchGame());
                break;
        }
        FrameLayout.LayoutParams row = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.RIGHT);
        row.setMargins(0, 0, px(40), px(34));
        buttons.setLayoutParams(row);
        if (buttons.getChildCount() > 0) {
            buttons.getChildAt(buttons.getChildCount() - 1).requestFocus();  // for a controller
        }
    }

    private void addButton(String label, boolean main, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(15));
        b.setTextColor(main ? SetupPainter.INK : SetupPainter.WHITE);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(px(18), 0, px(18), 0);
        b.setStateListAnimator(null);
        StateListDrawable background = new StateListDrawable();
        int colour = main ? SetupPainter.LIME : SetupPainter.ROW;
        background.addState(new int[] {android.R.attr.state_pressed},
                plate(main ? 0xFF9CC926 : 0xFF46505A, 0));
        background.addState(new int[] {android.R.attr.state_focused},
                plate(colour, main ? SetupPainter.WHITE : SetupPainter.LIME));
        background.addState(new int[0], plate(colour, 0));
        b.setBackground(background);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(40));
        lp.leftMargin = buttons.getChildCount() == 0 ? 0 : px(10);
        b.setOnClickListener(onClick);
        buttons.addView(b, lp);
    }

    private GradientDrawable plate(int colour, int border) {
        GradientDrawable plate = new GradientDrawable();
        plate.setColor(colour);
        plate.setCornerRadius(px(6));
        if (border != 0) {
            plate.setStroke(px(2), border);
        }
        return plate;
    }

    private int px(float points) {
        return Math.round(points * unit);
    }

    private final ConfigOverlayDialog.DriverActions driverActions =
            new ConfigOverlayDialog.DriverActions() {
                @Override
                public void onPickTurnipZip() {
                    askForFile(LauncherActivity.this, REQ_PICK_TURNIP);
                }

                @Override
                public void onSelectDriver(String name) {
                    try {
                        TurnipDriverManager.select(getFilesDir(), name);
                    } catch (java.io.IOException e) {
                        android.widget.Toast.makeText(LauncherActivity.this, e.getMessage(),
                                android.widget.Toast.LENGTH_LONG).show();
                    }
                    updatePage();
                }
            };

    private void chooseDriver() {
        ConfigOverlayDialog.chooseDriver(this, driverActions,
                () -> ConfigOverlayDialog.openTurnipPage(this));
    }

    private void openSettings() {
        ConfigOverlayDialog.show(this, new File(baseDir, "home"), driverActions,
                new ConfigOverlayDialog.SaveActions() {
                    @Override
                    public void onExportSaves() {
                        askForNewZip(LauncherActivity.this,
                                SaveDataManager.defaultBackupFilename(), REQ_EXPORT_SAVES);
                    }

                    @Override
                    public void onImportSaves() {
                        askForFile(LauncherActivity.this, REQ_IMPORT_SAVES);
                    }

                    @Override
                    public void onExportLog() {
                        saveLogAs();
                    }
                }, this::updatePage);
    }

    @Override
    public void onBackPressed() {
        if (screen == Screen.FAILED) {
            show(Screen.WELCOME);
        } else if (screen != Screen.WORKING) {  // there, only Cancel stops it
            super.onBackPressed();
        }
    }

    /** Lets the player pick a file; the answer goes to onActivityResult. */
    static void askForFile(Activity activity, int request) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        activity.startActivityForResult(intent, request);
    }

    static void askForNewZip(Activity activity, String name, int request) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        intent.putExtra(Intent.EXTRA_TITLE, name);
        activity.startActivityForResult(intent, request);
    }

    private void saveLogAs() {
        askForNewZip(this, LogExporter.defaultFilename(), REQ_EXPORT_LOG);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        Uri uri = data.getData();
        if (uri == null) {
            return;
        }
        if (requestCode == REQ_PICK_ISO) {
            startExtraction(uri);
        } else if (requestCode == REQ_PICK_TURNIP) {
            installTurnipFromUri(uri);
        } else if (requestCode == REQ_EXPORT_SAVES) {
            exportSavesToUri(uri);
        } else if (requestCode == REQ_IMPORT_SAVES) {
            importSavesFromUri(uri);
        } else if (requestCode == REQ_EXPORT_LOG) {
            saveLog(this, new File(baseDir, "home"), uri);
        }
    }

    static void saveLog(Activity activity, File homeDir, Uri uri) {
        new Thread(() -> {
            String message;
            try (java.io.OutputStream out = activity.getContentResolver().openOutputStream(uri)) {
                if (out == null) {
                    throw new IllegalStateException("Could not open destination file");
                }
                LogExporter.export(activity, homeDir, out);
                message = "Log saved.";
            } catch (Exception e) {
                Log.e(TAG, "Log export failed", e);
                message = "Could not save the log: " + e.getMessage();
            }
            final String text = message;
            activity.runOnUiThread(() -> android.widget.Toast.makeText(
                    activity, text, android.widget.Toast.LENGTH_LONG).show());
        }, "log-export").start();
    }

    private void exportSavesToUri(Uri uri) {
        try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) {
                throw new IllegalStateException("Could not open destination file");
            }
            int count = SaveDataManager.exportToZip(new File(baseDir, "home"), out);
            android.widget.Toast.makeText(this,
                    "Exported " + count + " save file(s).",
                    android.widget.Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Log.e(TAG, "Save data export failed", e);
            android.widget.Toast.makeText(this,
                    "Save export failed: " + e.getMessage(),
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void importSavesFromUri(Uri uri) {
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IllegalStateException("Could not open selected .zip");
            }
            int count = SaveDataManager.importFromZip(in, new File(baseDir, "home"));
            android.widget.Toast.makeText(this,
                    "Imported " + count + " save file(s). The game uses them from its next start.",
                    android.widget.Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Log.e(TAG, "Save data import failed", e);
            android.widget.Toast.makeText(this,
                    "Save import failed: " + e.getMessage(),
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void installTurnipFromUri(Uri uri) {
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IllegalStateException("Could not open selected .zip");
            }
            String driverName = TurnipDriverManager.installFromZip(in, getFilesDir(),
                    ConfigOverlayDialog.fileName(this, uri));
            Log.i(TAG, "Graphics driver installed: " + driverName);
            updatePage();
        } catch (Exception e) {
            Log.e(TAG, "Turnip driver install failed", e);
            android.widget.Toast.makeText(this,
                    "Driver install failed: " + e.getMessage(),
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void beginWork(boolean copy) {
        extracting = true;
        cancelled.set(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        withCopy = copy;
        copied = -1;
        copiedText = "";
        buildStep = null;
        built = -1;
        show(Screen.WORKING);
    }

    private void startExtraction(Uri uri) {
        if (extracting) {
            return;
        }
        beginWork(true);
        workerThread = new Thread(() -> runExtraction(uri), "iso-extract");
        workerThread.start();
    }

    private void runExtraction(Uri uri) {
        long[] lastUiUpdate = {0L};
        try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(uri, "r")) {
            if (pfd == null) {
                throw new IllegalStateException("Could not open selected file.");
            }
            try (FileInputStream fis = new FileInputStream(pfd.getFileDescriptor());
                 FileChannel channel = fis.getChannel()) {

                XdvdfsExtractor.ExtractionPlan plan =
                        XdvdfsExtractor.inspect(channel, XdvdfsExtractor.EXPECTED_XEX_SHA256);

                long availBytes = new StatFs(baseDir.getAbsolutePath()).getAvailableBytes();
                XdvdfsExtractor.checkFreeSpace(availBytes, plan.totalBytes, FREE_SPACE_HEADROOM_BYTES);

                XdvdfsExtractor.deleteRecursive(stagingDir);
                runOnUiThread(() -> {
                    copied = 0;
                    updatePage();
                });

                XdvdfsExtractor.extract(channel, plan, stagingDir, cancelled,
                        (bytesDone, totalBytes, filesDone, totalFiles, currentFile) -> {
                            long now = System.currentTimeMillis();
                            if (now - lastUiUpdate[0] < 100 && bytesDone < totalBytes) {
                                return;
                            }
                            lastUiUpdate[0] = now;
                            String detail = String.format(Locale.US, "%.1f of %.1f GB, %d of %d files",
                                    bytesDone / 1e9, totalBytes / 1e9, filesDone, totalFiles);
                            runOnUiThread(() -> {
                                copied = totalBytes > 0 ? (double) bytesDone / totalBytes : 1;
                                copiedText = detail;
                                if (!cancelled.get()) {
                                    updatePage();
                                }
                            });
                        });

                XdvdfsExtractor.finalizeInstall(baseDir, stagingDir, gameDir, plan.xexSha256);

                Log.i(TAG, "ISO extracted successfully: " + plan.files.size()
                        + " files, " + plan.totalBytes + " bytes");
            }
        } catch (XdvdfsExtractor.CancelledException e) {
            Log.i(TAG, "ISO extraction cancelled by user");
            XdvdfsExtractor.deleteRecursive(stagingDir);
            runOnUiThread(() -> {
                finishExtractionUi();
                show(Screen.WELCOME);
            });
            return;
        } catch (Exception e) {
            Log.e(TAG, "ISO extraction failed", e);
            XdvdfsExtractor.deleteRecursive(stagingDir);
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            runOnUiThread(() -> {
                finishExtractionUi();
                error = msg;
                show(Screen.FAILED);
            });
            return;
        }
        runBuild();
    }

    private void finishExtractionUi() {
        extracting = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (startWhenResumed) {
            launchGame();
        }
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    private void launchGame() {
        if (!resumed) {
            // The player is in another app: Android would not let this one start the game.
            startWhenResumed = true;
            return;
        }
        startWhenResumed = false;
        if (Rr6Activity.gameRunning) {
            finish();
            return;
        }
        // commit: a crash must not lose it.
        prefs(this).edit().putBoolean(PREF_START_PENDING, true).commit();
        Intent intent = new Intent(this, Rr6Activity.class);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        cancelled.set(true);
        super.onDestroy();
    }
}
