package com.rr6.recomp;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Bundle;
import android.system.Os;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.libsdl.app.SDLActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * SDL3 activity for the Ridge Racer 6 recompilation, with the full on-screen Xbox 360 pad.
 *
 * The game data is read from Android/data/com.rr6.recomp/files/game.
 * HOME, XDG_DATA_HOME, TMPDIR and REX_APP_FOLDER are set before SDL loads
 * libmain.so, because ReXGlue keeps its config, saves, shader cache and logs
 * in those folders (an app process has no /tmp and its executable is
 * app_process64).
 *
 * A Mesa Turnip driver the player has installed (TurnipDriverManager) is loaded
 * through the SDK's libadrenotools integration. Without one the device's own
 * Vulkan driver is used.
 */
public final class Rr6Activity extends SDLActivity
        implements TouchControlsView.Host, InputManager.InputDeviceListener {
    private static final String TAG = "RR6";
    private static final int REQ_PICK_TURNIP = 1002;
    private static final int REQ_EXPORT_SAVES = 1003;
    private static final int REQ_IMPORT_SAVES = 1004;
    private static final int REQ_EXPORT_LOG = 1005;
    /** A game that runs this long has started (LauncherActivity.markStarted). */
    private static final long STARTED_AFTER_MS = 30000;

    // True while a Rr6Activity instance exists in this process.
    // LauncherActivity checks it on re-entry (launcher icon tap while the
    // game is running) so it returns to the running game instead of
    // stacking a second Rr6Activity and restarting the engine.
    static volatile boolean gameRunning;

    private File gameRoot;
    private File homeDir;
    private File turnipDir;
    // START from a keyboard (key events). The full touch pad in
    // TouchControlsView drives the same native state; this mask is merged into it.
    private volatile int touchButtons;
    private static final int XINPUT_START = 0x0010;

    private TouchControlsView controls;
    private LinearLayout toolbar;
    private Button homeButton;
    private boolean gamepadActive;
    private InputManager inputManager;

    private static native void rex_sdl_set_touch_gamepad_state(short buttons, short leftX, short leftY,
            short rightX, short rightY, byte leftTrigger, byte rightTrigger);

    /** The menu inside the game: opens it, or goes one step back in it. */
    private static native void nativeMenuKey();

    /** Frames per second, or -1 while the display is off or a menu is open. */
    private static native int nativeFps();

    /** A line for the game's own log. */
    private static native void nativeLog(String line);

    private static final long FPS_EVERY_MS = 500;
    private final android.os.Handler fpsHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private TextView fpsLabel;
    private int fpsShown = -1;
    private String displayReport = "";

    // For the game's menu, which asks on its own thread (touch_gamepad_jni.cpp).
    private static volatile String driverName = "";
    private static volatile boolean touchControls;

    static String driverName() {
        return driverName;
    }

    static boolean touchControls() {
        return touchControls;
    }

    static boolean gpuBoost() {
        return mSingleton != null && GpuBoost.wanted(mSingleton);
    }

    static void setGpuBoost(boolean on) {
        onActivity(activity -> {
            GpuBoost.setWanted(activity, on);
            activity.log(GpuBoost.gameInFront(activity, true));
        });
    }

    static void setTouchControls(boolean on) {
        touchControls = on;
        onActivity(activity -> {
            if (activity.controls != null) {
                activity.controls.turnOn(on);
            }
        });
    }

    /** A line of the menu's "Advanced" page was chosen. */
    static void menuAction(String name) {
        onActivity(activity -> activity.openFromMenu(name));
    }

    private interface OnActivity {
        void run(Rr6Activity activity);
    }

    private static void onActivity(OnActivity work) {
        if (mSingleton instanceof Rr6Activity) {
            Rr6Activity activity = (Rr6Activity) mSingleton;
            activity.runOnUiThread(() -> work.run(activity));
        }
    }

    private void updateDriverName() {
        String name = TurnipDriverManager.activeName(getFilesDir());
        driverName = name == null ? "The device's own" : name;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        gameRunning = true;
        File base = getExternalFilesDir(null);
        if (base == null) {
            base = getFilesDir();
        }
        gameRoot = new File(base, "game");
        homeDir = new File(base, "home");
        if (!homeDir.exists() && !homeDir.mkdirs()) {
            Log.w(TAG, "Could not create " + homeDir);
        }
        try {
            File before = SaveDataManager.placeImported(homeDir);
            if (before != null) {
                Log.i(TAG, "Imported saves are in place; the ones before are in " + before);
            }
        } catch (java.io.IOException e) {
            Log.e(TAG, "The imported saves could not be put in place", e);
        }
        installProgramFiles();
        turnipDir = TurnipDriverManager.isInstalled(getFilesDir())
                ? new File(getFilesDir(), TurnipDriverManager.TURNIP_REL_DIR) : null;
        updateDriverName();
        try {
            Os.setenv("HOME", homeDir.getAbsolutePath(), true);
            Os.setenv("XDG_DATA_HOME", homeDir.getAbsolutePath(), true);
            Os.setenv("TMPDIR", getCacheDir().getAbsolutePath(), true);
            Os.setenv("REX_APP_FOLDER", homeDir.getAbsolutePath(), true);
        } catch (Exception e) {
            Log.e(TAG, "Could not set the runtime environment", e);
        }
        Log.i(TAG, "Game data root: " + gameRoot.getAbsolutePath());
        super.onCreate(savedInstanceState);
        useSixtyHertz();
        inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
        addTouchOverlay();
        addFpsLabel();
        new android.os.Handler(getMainLooper()).postDelayed(
                () -> LauncherActivity.markStarted(getApplicationContext()), STARTED_AFTER_MS);
    }

    /**
     * The frame rate, above the picture instead of in it: drawn into the
     * picture it would send every frame through the menu's thread. Looks like
     * the one on the computer (src/pause_menu.cpp).
     */
    private void addFpsLabel() {
        if (mLayout == null) {
            return;
        }
        float u = Math.max(getResources().getDisplayMetrics().heightPixels, 480) / 720f;
        fpsLabel = new TextView(this);
        fpsLabel.setTextColor(0xFFBFF52E);
        fpsLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17 * u);
        fpsLabel.setIncludeFontPadding(false);
        fpsLabel.setPadding(Math.round(6 * u), Math.round(3 * u), Math.round(6 * u),
                Math.round(3 * u));
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xA5080A0C);
        back.setCornerRadius(4 * u);
        fpsLabel.setBackground(back);
        fpsLabel.setVisibility(View.GONE);
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.WRAP_CONTENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(Math.round(6 * u), Math.round(5 * u), 0, 0);
        mLayout.addView(fpsLabel, params);
    }

    /** Twice a second while the game is in front; touches the view only when the number changes. */
    private final Runnable showFps = new Runnable() {
        @Override
        public void run() {
            fpsHandler.postDelayed(this, FPS_EVERY_MS);
            log(GpuBoost.sample());
            int fps;
            try {
                fps = nativeFps();
            } catch (UnsatisfiedLinkError e) {
                return; // the game's library is not loaded yet
            }
            if (fpsLabel == null || fps == fpsShown) {
                return;
            }
            fpsShown = fps;
            if (fps >= 0) {
                fpsLabel.setText(fps + " fps");
            }
            fpsLabel.setVisibility(fps >= 0 ? View.VISIBLE : View.GONE);
        }
    };

    private void reportDisplay(String line) {
        Log.i(TAG, line);
        displayReport += line + "\n";
        // Late enough for the game to have opened its log.
        fpsHandler.removeCallbacks(sendDisplayReport);
        fpsHandler.postDelayed(sendDisplayReport, 5000);
    }

    /** A line for the game's log; null = nothing to say. */
    private void log(String line) {
        if (line == null) {
            return;
        }
        Log.i(TAG, line);
        try {
            nativeLog(line);
        } catch (UnsatisfiedLinkError e) {
            // The game's library is not loaded yet; logcat has it.
        }
    }

    /**
     * Hides the status bar and the navigation bar, again every time the game gets the focus back: on the AYN Thor a
     * black strip stayed at the top. Says in the log where the picture then is.
     */
    private void hideBars() {
        android.view.Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            android.view.WindowInsetsController bars = window.getInsetsController();
            if (bars != null) {
                bars.setSystemBarsBehavior(
                        android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                bars.hide(android.view.WindowInsets.Type.systemBars());
            }
        }
        fpsHandler.removeCallbacks(reportWindow);
        fpsHandler.postDelayed(reportWindow, 3000);
    }

    private final Runnable reportWindow = () -> {
        if (mSurface == null) {
            return;
        }
        int[] at = new int[2];
        mSurface.getLocationOnScreen(at);
        String bars = "";
        android.view.WindowInsets insets = mSurface.getRootWindowInsets();
        if (Build.VERSION.SDK_INT >= 30 && insets != null) {
            bars = ", status bar " + (insets.isVisible(android.view.WindowInsets.Type.statusBars()) ? "shown" : "hidden")
                    + ", navigation bar "
                    + (insets.isVisible(android.view.WindowInsets.Type.navigationBars()) ? "shown" : "hidden")
                    + ", insets " + insets.getInsets(android.view.WindowInsets.Type.systemBars()
                            | android.view.WindowInsets.Type.displayCutout());
        }
        android.util.DisplayMetrics screen = new android.util.DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(screen);
        log("[window] picture at " + at[0] + "," + at[1] + ", " + mSurface.getWidth() + "x" + mSurface.getHeight()
                + " of " + screen.widthPixels + "x" + screen.heightPixels + bars);
    };

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideBars();
        }
    }

    private final Runnable sendDisplayReport = () -> {
        String report = displayReport;
        displayReport = "";
        try {
            for (String line : report.split("\n")) {
                nativeLog(line);
            }
        } catch (UnsatisfiedLinkError e) {
            Log.w(TAG, "No native log", e);
        }
    };

    /**
     * Holds the display at 60 Hz, one refresh for each of the game's frames: on
     * the Odin 3 about one frame a minute was then on screen for too long or too
     * short, at 120 Hz about 48 (which in turn showed them some 16 to 33 ms
     * sooner). Without 60 Hz, the lowest whole multiple of it.
     */
    private void useSixtyHertz() {
        Display display = getWindowManager().getDefaultDisplay();
        Display.Mode now = display.getMode();
        Display.Mode best = null;
        for (Display.Mode mode : display.getSupportedModes()) {
            float times = mode.getRefreshRate() / 60f;
            boolean whole = Math.round(times) >= 1 && Math.abs(times - Math.round(times)) < 0.02f;
            if (whole && mode.getPhysicalWidth() == now.getPhysicalWidth()
                    && mode.getPhysicalHeight() == now.getPhysicalHeight()
                    && (best == null || mode.getRefreshRate() < best.getRefreshRate())) {
                best = mode;
            }
        }
        StringBuilder modes = new StringBuilder();
        for (Display.Mode mode : display.getSupportedModes()) {
            modes.append(' ').append(mode.getPhysicalWidth()).append('x')
                    .append(mode.getPhysicalHeight()).append('@').append(mode.getRefreshRate());
        }
        reportDisplay("[display] modes:" + modes);
        reportDisplay("[display] now " + now.getRefreshRate() + " Hz, asking for "
                + (best == null ? "nothing" : best.getRefreshRate() + " Hz"));
        if (best == null) {
            return;
        }
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.preferredDisplayModeId = best.getModeId();
        getWindow().setAttributes(attributes);

        if (mSurface == null) {
            return;
        }
        final float rate = best.getRefreshRate();
        mSurface.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
                if (Build.VERSION.SDK_INT >= 30 && holder.getSurface().isValid()) {
                    holder.getSurface().setFrameRate(rate,
                            Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
                }
                reportDisplay("[display] surface " + width + "x" + height + ", display at "
                        + getWindowManager().getDefaultDisplay().getRefreshRate() + " Hz");
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
            }
        });
        if (Build.VERSION.SDK_INT >= 30) {
            // Sticks and triggers as they come, not collected until the next refresh.
            mSurface.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_JOYSTICK);
        }
    }

    /**
     * Copies the files the desktop builds keep next to the program (default
     * settings, controller database, unlock sound) into home, which is the
     * program folder here (REX_APP_FOLDER). Existing files are kept: the
     * settings are the player's.
     */
    private void installProgramFiles() {
        String[] names = {"rr6_recomp.toml", "gamecontrollerdb.txt", "sounds/achievement.wav"};
        byte[] buffer = new byte[64 * 1024];
        for (String name : names) {
            File target = new File(homeDir, name);
            if (target.isFile() && target.length() > 0) {
                continue;
            }
            File parent = target.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                Log.w(TAG, "Could not create " + parent);
                continue;
            }
            File tmp = new File(parent, target.getName() + ".tmp");
            try (InputStream in = getAssets().open(name);
                 FileOutputStream out = new FileOutputStream(tmp)) {
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                }
            } catch (Exception exc) {
                Log.w(TAG, "Could not install " + name, exc);
                tmp.delete();
                continue;
            }
            if (!tmp.renameTo(target)) {
                Log.w(TAG, "Could not place " + target);
                tmp.delete();
            }
        }
    }

    /** Made on this device from the player's disc; not part of the app. */
    private File gameLibrary() {
        return GameBuilder.library(LauncherActivity.programDir(this));
    }

    /** Always landscape: SDL would let a phone turn the resizable window upright. */
    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    @Override
    public void loadLibraries() {
        System.loadLibrary("SDL3");
        System.load(gameLibrary().getAbsolutePath());
    }

    @Override
    protected String getMainSharedObject() {
        return gameLibrary().getAbsolutePath();
    }

    @Override
    protected String[] getArguments() {
        List<String> args = new ArrayList<>();
        args.add("--game_data_root=" + gameRoot.getAbsolutePath());
        args.add("--gpu_plugin=xenos");
        // Mobile Vulkan compatibility pins: many mobile GPUs lack
        // geometryShader, and fillModeNonSolid is unreliable on mobile;
        // requiring either can reject the phone GPU. The SDK keeps fallback
        // primitive-emulation / solid-fill paths when a feature is absent.
        // Command line outranks rr6_recomp.toml (kCommandLine > kConfig);
        // these are kInitOnly and this app performs no runtime override.
        args.add("--no-vulkan_require_geometry_shader");
        args.add("--no-vulkan_require_fill_mode_non_solid");
        if (turnipDir != null) {
            args.add("--android_native_lib_dir="
                    + getApplicationInfo().nativeLibraryDir);
            args.add("--android_gpu_driver_dir=" + turnipDir.getAbsolutePath() + "/");
            args.add("--android_gpu_driver_name=" + TurnipDriverManager.TURNIP_LIB);
            args.add("--android_tmp_dir=" + getCacheDir().getAbsolutePath());
        }
        String renderer = LauncherActivity.queryEglGpuInfo()[0];
        boolean slow = GpuSupport.onlyOriginalResolution(renderer);
        Log.i(TAG, "Graphics chip: " + renderer + (slow ? ", 720p only" : ""));
        if (slow) {
            args.add("--rr6_max_lines=720");
        }
        // This test version: the shortcut for copies can be switched in the menu, the chip's time is in the log.
        args.add("--gpu_atalho_resolve=true");
        if (new File(GpuSupport.KGSL_DEVICE_PATH).exists()) {
            args.add("--gpu_cronometro=true");
        }
        args.add("--log_flush_interval=1");
        return args.toArray(new String[0]);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (controls == null) {
            return;
        }
        controls.onHostResume();
        log(GpuBoost.gameInFront(this, true));
        fpsHandler.removeCallbacks(showFps);
        fpsHandler.postDelayed(showFps, FPS_EVERY_MS);
        if (inputManager != null) {
            inputManager.registerInputDeviceListener(this, null);
            refreshGamepads();
        }
    }

    @Override
    protected void onPause() {
        fpsHandler.removeCallbacks(showFps);
        if (inputManager != null) {
            inputManager.unregisterInputDeviceListener(this);
        }
        if (controls != null && controls.isEditing()) {
            controls.setEditing(false);
        }
        releaseTouchState();
        log(GpuBoost.gameInFront(this, false));
        LauncherActivity.markStarted(getApplicationContext());
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        gameRunning = false;
        fpsHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---- Physical gamepads ---------------------------------------------------------------------------------

    private static boolean isGamepad(InputDevice device) {
        if (device == null || device.isVirtual()) {
            return false;
        }
        int sources = device.getSources();
        return (sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (sources & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    private void refreshGamepads() {
        if (controls == null || inputManager == null) {
            return;
        }
        boolean any = false;
        for (int id : inputManager.getInputDeviceIds()) {
            any |= isGamepad(inputManager.getInputDevice(id));
        }
        gamepadActive = any;
        if (any) {
            controls.onGamepadActive();
        } else {
            controls.onGamepadGone();
        }
        updateHomeButtonVisibility();
    }

    private void updateHomeButtonVisibility() {
        if (homeButton == null) {
            return;
        }
        boolean editing = controls != null && controls.isEditing();
        boolean hideForPad = gamepadActive && controls != null && controls.hideWithGamepad;
        homeButton.setVisibility((editing || hideForPad) ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onInputDeviceAdded(int deviceId) {
        refreshGamepads();
    }

    @Override
    public void onInputDeviceRemoved(int deviceId) {
        refreshGamepads();
    }

    @Override
    public void onInputDeviceChanged(int deviceId) {
        refreshGamepads();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (controls != null && isGamepad(event.getDevice())) {
            gamepadActive = true;
            controls.onGamepadActive();
            updateHomeButtonVisibility();
        }
        // Enter key -> gamepad START: the game only
        // listens to gamepad input (XamInput). Route
        // it through the same touch-button state as the overlay START button.
        // Gamepad buttons (e.g. keyevent 108) keep their own path untouched.
        int keyCode = event.getKeyCode();
        if (keyCode == KeyEvent.KEYCODE_BUTTON_MODE || keyCode == KeyEvent.KEYCODE_BACK) {
            // Android makes a Back key out of a pad's B button that nobody used.
            if ((event.getFlags() & KeyEvent.FLAG_FALLBACK) == 0
                    && event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                nativeMenuKey();
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
            int action = event.getAction();
            if (action == KeyEvent.ACTION_DOWN) {
                setTouchButton(XINPUT_START, true);
            } else if (action == KeyEvent.ACTION_UP) {
                setTouchButton(XINPUT_START, false);
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (controls != null && isGamepad(event.getDevice())) {
            gamepadActive = true;
            controls.onGamepadActive();
            updateHomeButtonVisibility();
        }
        return super.dispatchGenericMotionEvent(event);
    }

    // ---- Layout editor -------------------------------------------------------------------------------------

    @Override
    public void onEditModeChanged(boolean editing) {
        if (toolbar != null) {
            toolbar.setVisibility(editing ? View.VISIBLE : View.GONE);
        }
        updateHomeButtonVisibility();
    }

    private LinearLayout buildToolbar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setGravity(Gravity.CENTER_HORIZONTAL);
        bar.setPadding(dp(10), dp(6), dp(10), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE6121A22);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), 0x55FFFFFF);
        bar.setBackground(bg);

        TextView hint = new TextView(this);
        hint.setText("Tap a control to select it · drag to move · pinch to resize");
        hint.setTextColor(0xCCFFFFFF);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        bar.addView(hint);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(toolButton("Size -", v -> controls.resizeSelected(1f / 1.12f)));
        row.addView(toolButton("Size +", v -> controls.resizeSelected(1.12f)));
        row.addView(toolButton("Show / hide", v -> controls.toggleSelectedVisible()));
        row.addView(toolButton("Settings", v -> showSettings()));
        row.addView(toolButton("Reset", v -> confirmReset()));
        Button done = toolButton("Done", v -> controls.setEditing(false));
        ((GradientDrawable) done.getBackground()).setColor(SetupPainter.LIME);
        row.addView(done);
        bar.addView(row);
        return bar;
    }

    private Button toolButton(String label, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SetupPainter.ROW);
        bg.setCornerRadius(dp(10));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), dp(6), dp(4), 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(onClick);
        return b;
    }

    private void confirmReset() {
        new AlertDialog.Builder(this, R.style.AppDialog)
                .setTitle("Reset controls")
                .setMessage("Reset the size and position of every control to the originals?")
                .setPositiveButton("Reset", (d, w) -> controls.resetLayout())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showSettings() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(8), dp(20), dp(8));

        panel.addView(toggle("Vibrate on press", controls.haptics, on -> controls.haptics = on));
        panel.addView(toggle("Hide controls when using a gamepad", controls.hideWithGamepad,
                on -> controls.hideWithGamepad = on));
        panel.addView(slider("Control opacity", 15, 100,
                Math.round(controls.opacity * 100), v -> {
                    controls.opacity = v / 100f;
                    controls.invalidate();
                }));

        new AlertDialog.Builder(this, R.style.AppDialog)
                .setTitle("Control settings")
                .setView(panel)
                .setPositiveButton("Close", (d, w) -> {
                    controls.save();
                    updateHomeButtonVisibility();
                })
                .setOnDismissListener(d -> {
                    controls.save();
                    updateHomeButtonVisibility();
                })
                .show();
    }

    private interface OnToggle {
        void set(boolean on);
    }

    private interface OnValue {
        void set(int value);
    }

    private View toggle(String label, boolean value, OnToggle onToggle) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        s.setChecked(value);
        s.setPadding(0, dp(8), 0, dp(8));
        s.setOnCheckedChangeListener((v, on) -> onToggle.set(on));
        return s;
    }

    private View slider(String label, int min, int max, int value, OnValue onValue) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(8), 0, dp(4));
        TextView title = new TextView(this);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        box.addView(title);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(Math.max(0, Math.min(max - min, value - min)));
        title.setText(label + ": " + value + " %");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                title.setText(label + ": " + (progress + min) + " %");
                onValue.set(progress + min);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        box.addView(bar);
        return box;
    }

    // Touch gamepad: taps/keyevents never reach guest XamInput (SDL only
    // consumes GAMEPAD/STICK sources), so the menus cannot be used
    // without a physical pad. The full Xbox 360 touch pad (see TouchControlsView)
    // drives the SDK touch device (user 0); see touch_gamepad_jni.cpp.
    private void addTouchOverlay() {
        if (mLayout == null) {
            return;
        }
        // Full pad: left/right sticks, A/B/X/Y, D-pad, LB/RB, LT/RT and
        // BACK/START. TouchControlsView owns all pointer tracking and sends
        // the XInput state through touch_gamepad_jni.cpp.
        controls = new TouchControlsView(this);
        controls.setHost(this);
        touchControls = controls.isTurnedOn();
        mLayout.addView(controls, new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.MATCH_PARENT,
                RelativeLayout.LayoutParams.MATCH_PARENT));

        // Editor toolbar (size/show-hide/reset/settings/done), hidden in play.
        toolbar = buildToolbar();
        RelativeLayout.LayoutParams toolbarParams = new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.WRAP_CONTENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT);
        toolbarParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        toolbarParams.addRule(RelativeLayout.CENTER_HORIZONTAL);
        toolbarParams.setMargins(0, 0, 0, dp(12));
        toolbar.setVisibility(View.GONE);
        mLayout.addView(toolbar, toolbarParams);

        // Bottom-center Home button for opening the config overlay.
        homeButton = new Button(this);
        homeButton.setText("MENU");
        homeButton.setAllCaps(true);
        homeButton.setTextColor(0xCCFFFFFF);
        homeButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        homeButton.setMinHeight(0);
        homeButton.setMinimumHeight(0);
        homeButton.setMinWidth(0);
        homeButton.setMinimumWidth(0);
        homeButton.setPadding(dp(14), dp(6), dp(14), dp(6));
        GradientDrawable homeBg = new GradientDrawable();
        homeBg.setColor(0x88121A22);
        homeBg.setCornerRadius(dp(14));
        homeBg.setStroke(dp(1), 0x55FFFFFF);
        homeButton.setBackground(homeBg);
        homeButton.setOnClickListener(v -> nativeMenuKey());
        RelativeLayout.LayoutParams homeParams = new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.WRAP_CONTENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT);
        homeParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        homeParams.addRule(RelativeLayout.CENTER_HORIZONTAL);
        homeParams.setMargins(0, 0, 0, dp(10));
        mLayout.addView(homeButton, homeParams);
    }

    private void setTouchButton(int mask, boolean down) {
        int state;
        synchronized (this) {
            if (down) {
                touchButtons |= mask;
            } else {
                touchButtons &= ~mask;
            }
            state = touchButtons;
        }
        if (controls != null) {
            // Merge with the full pad so a held A/START is not clobbered when
            // a stick or trigger update arrives from TouchControlsView.
            controls.setExternalButtons(state);
        } else {
            rex_sdl_set_touch_gamepad_state((short) state, (short) 0, (short) 0,
                    (short) 0, (short) 0, (byte) 0, (byte) 0);
        }
    }

    private void releaseTouchState() {
        int held;
        synchronized (this) {
            held = touchButtons;
            touchButtons = 0;
        }
        if (controls != null) {
            controls.onHostPause();
        } else if (held != 0) {
            // Only when the key path actually drove the native state.
            rex_sdl_set_touch_gamepad_state((short) 0, (short) 0, (short) 0,
                    (short) 0, (short) 0, (byte) 0, (byte) 0);
        }
    }

    private void openFromMenu(String action) {
        releaseTouchState();
        switch (action) {
            case "driver":
                ConfigOverlayDialog.chooseDriver(this, driverActions,
                        () -> ConfigOverlayDialog.openTurnipPage(this));
                break;
            case "touch_layout":
                if (controls != null) {
                    controls.setEditing(true);
                }
                break;
            case "export_saves":
                if (SaveDataManager.hasSaveData(homeDir)) {
                    LauncherActivity.askForNewZip(this, SaveDataManager.defaultBackupFilename(), REQ_EXPORT_SAVES);
                } else {
                    Toast.makeText(this, "There are no saves yet.", Toast.LENGTH_SHORT).show();
                }
                break;
            case "import_saves":
                LauncherActivity.askForFile(Rr6Activity.this, REQ_IMPORT_SAVES);
                break;
            case "save_log":
                LauncherActivity.askForNewZip(this, LogExporter.defaultFilename(), REQ_EXPORT_LOG);
                break;
            case "import_disc":
                new AlertDialog.Builder(this, R.style.AppDialog)
                        .setTitle("Import the .iso again")
                        .setMessage("This ends the game and opens the page for your disc image. "
                                + "Your saves and settings stay.")
                        .setPositiveButton("Continue", (d, w) -> importDisc())
                        .setNegativeButton("Cancel", null)
                        .show();
                break;
            default:
                Log.w(TAG, "Unknown menu action " + action);
        }
    }

    private void importDisc() {
        android.content.Intent intent = new android.content.Intent(this, LauncherActivity.class);
        intent.putExtra(LauncherActivity.EXTRA_REIMPORT, true);
        restartWith(intent);
    }

    private final ConfigOverlayDialog.DriverActions driverActions =
            new ConfigOverlayDialog.DriverActions() {
                @Override
                public void onPickTurnipZip() {
                    LauncherActivity.askForFile(Rr6Activity.this, REQ_PICK_TURNIP);
                }

                @Override
                public void onSelectDriver(String name) {
                    try {
                        TurnipDriverManager.select(getFilesDir(), name);
                    } catch (java.io.IOException e) {
                        Toast.makeText(Rr6Activity.this, e.getMessage(),
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    updateDriverName();
                    ConfigOverlayDialog.promptRestart(
                            Rr6Activity.this,
                            "GPU driver changed",
                            (name == null ? "The device's own driver" : name)
                                    + " is used from the next start. Restart the game now?",
                            Rr6Activity.this::restartApp);
                }
            };

    private void restartApp() {
        restartWith(new android.content.Intent(Rr6Activity.this, LauncherActivity.class));
    }

    /** In a new process: the engine cannot start twice in one. */
    private void restartWith(android.content.Intent intent) {
        LauncherActivity.markStarted(getApplicationContext());
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
        System.exit(0);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        android.net.Uri uri = data.getData();
        if (uri == null) {
            return;
        }
        if (requestCode == REQ_EXPORT_LOG) {
            LauncherActivity.saveLog(this, homeDir, uri);
        } else if (requestCode == REQ_PICK_TURNIP) {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    throw new IllegalStateException("Could not open selected .zip");
                }
                String installed = TurnipDriverManager.installFromZip(in, getFilesDir(),
                        ConfigOverlayDialog.fileName(this, uri));
                updateDriverName();
                Log.i(TAG, "Installed custom Turnip driver from picker: " + installed);
                ConfigOverlayDialog.promptRestart(
                        this,
                        "Turnip Driver Installed",
                        "Installed " + installed + ". Restart the game now to apply the new Vulkan driver?",
                        this::restartApp);
            } catch (Exception e) {
                Log.e(TAG, "Custom Turnip driver install failed", e);
                new AlertDialog.Builder(this, R.style.AppDialog)
                        .setTitle("Driver Install Failed")
                        .setMessage(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName())
                        .setPositiveButton("OK", null)
                        .show();
            }
        } else if (requestCode == REQ_EXPORT_SAVES) {
            try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) {
                    throw new IllegalStateException("Could not open destination file");
                }
                int count = SaveDataManager.exportToZip(homeDir, out);
                Log.i(TAG, "Exported " + count + " save file(s)");
                android.widget.Toast.makeText(
                        this,
                        "Exported " + count + " save file(s).",
                        android.widget.Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Log.e(TAG, "Save data export failed", e);
                new AlertDialog.Builder(this, R.style.AppDialog)
                        .setTitle("Save Export Failed")
                        .setMessage(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName())
                        .setPositiveButton("OK", null)
                        .show();
            }
        } else if (requestCode == REQ_IMPORT_SAVES) {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    throw new IllegalStateException("Could not open selected .zip");
                }
                int count = SaveDataManager.importFromZip(in, homeDir);
                Log.i(TAG, "Imported " + count + " save file(s)");
                ConfigOverlayDialog.promptRestart(
                        this,
                        "Saves imported",
                        "The game uses them from its next start and keeps the ones you have now beside "
                                + "them. Restart now?",
                        this::restartApp);
            } catch (Exception e) {
                Log.e(TAG, "Save data import failed", e);
                new AlertDialog.Builder(this, R.style.AppDialog)
                        .setTitle("Save Import Failed")
                        .setMessage(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName())
                        .setPositiveButton("OK", null)
                        .show();
            }
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}

