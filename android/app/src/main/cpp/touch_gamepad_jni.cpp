// The on-screen pad: hands its state to the SDK's touch device (player 1).
//
// Button bits are XInput's (X_INPUT_GAMEPAD_*). Sticks are -32768..32767,
// triggers 0..255. The order of the arguments is the SDK's.
#include <cstdint>
#include <string>

#include <jni.h>

#include <SDL3/SDL_system.h>

#include <rex/input/sdl/sdl_input_driver.h>

#include <rex/logging.h>

#include "app_actions.h"
#include "overlay_input.h"
#include "pause_menu.h"

extern "C" JNIEXPORT void JNICALL Java_com_rr6_recomp_Rr6Activity_nativeMenuKey(JNIEnv*, jclass) {
  rr6::PressMenuKey();
}

// The frame rate display is a view of the app (Rr6Activity.showFps).
extern "C" JNIEXPORT jint JNICALL Java_com_rr6_recomp_Rr6Activity_nativeFps(JNIEnv*, jclass) {
  return rr6::FpsToShow();
}

// The system log leaves out ordinary messages on some devices: into the game's own log.
extern "C" JNIEXPORT void JNICALL Java_com_rr6_recomp_Rr6Activity_nativeLog(JNIEnv* env, jclass,
                                                                            jstring text) {
  if (const char* chars = env->GetStringUTFChars(text, nullptr)) {
    REXLOG_INFO("{}", chars);
    env->ReleaseStringUTFChars(text, chars);
  }
}

// The game's menu (src/pause_menu.cpp) and the app, both ways. All of it on the
// thread that draws the menu, which SDL has attached to Java.
namespace {

struct App {
  JNIEnv* env = nullptr;
  jobject activity = nullptr;
  jclass type = nullptr;

  App() : env(static_cast<JNIEnv*>(SDL_GetAndroidJNIEnv())) {
    activity = env ? static_cast<jobject>(SDL_GetAndroidActivity()) : nullptr;
    // From the object: FindClass does not know the app's classes on this thread.
    type = activity ? env->GetObjectClass(activity) : nullptr;
  }
  ~App() {
    if (!env) return;
    if (env->ExceptionCheck()) env->ExceptionClear();
    if (type) env->DeleteLocalRef(type);
    if (activity) env->DeleteLocalRef(activity);
  }
  jmethodID Method(const char* name, const char* signature) const {
    return type ? env->GetStaticMethodID(type, name, signature) : nullptr;
  }
};

}  // namespace

void Rr6AppAction(const char* name) {
  const App app;
  if (jmethodID method = app.Method("menuAction", "(Ljava/lang/String;)V")) {
    if (jstring text = app.env->NewStringUTF(name)) {
      app.env->CallStaticVoidMethod(app.type, method, text);
      app.env->DeleteLocalRef(text);
    }
  }
}

std::string Rr6DriverName() {
  const App app;
  std::string name;
  if (jmethodID method = app.Method("driverName", "()Ljava/lang/String;")) {
    auto text = static_cast<jstring>(app.env->CallStaticObjectMethod(app.type, method));
    if (text && !app.env->ExceptionCheck()) {
      if (const char* chars = app.env->GetStringUTFChars(text, nullptr)) {
        name = chars;
        app.env->ReleaseStringUTFChars(text, chars);
      }
      app.env->DeleteLocalRef(text);
    }
  }
  return name.empty() ? "Choose" : name;
}

bool Rr6TouchControls() {
  const App app;
  jmethodID method = app.Method("touchControls", "()Z");
  return method && app.env->CallStaticBooleanMethod(app.type, method);
}

bool Rr6GpuBoost() {
  const App app;
  jmethodID method = app.Method("gpuBoost", "()Z");
  return method && app.env->CallStaticBooleanMethod(app.type, method);
}

void Rr6SetGpuBoost(bool on) {
  const App app;
  if (jmethodID method = app.Method("setGpuBoost", "(Z)V")) {
    app.env->CallStaticVoidMethod(app.type, method, static_cast<jboolean>(on));
  }
}

void Rr6SetTouchControls(bool on) {
  const App app;
  if (jmethodID method = app.Method("setTouchControls", "(Z)V")) {
    app.env->CallStaticVoidMethod(app.type, method, static_cast<jboolean>(on));
  }
}

extern "C" JNIEXPORT void JNICALL Java_com_rr6_recomp_TouchControlsView_nativeSetTouchState(
    JNIEnv*, jclass, jint buttons, jint left_x, jint left_y, jint right_x, jint right_y,
    jint left_trigger, jint right_trigger) {
  rex_sdl_set_touch_gamepad_state(
      static_cast<uint16_t>(buttons), static_cast<int16_t>(left_x), static_cast<int16_t>(left_y),
      static_cast<int16_t>(right_x), static_cast<int16_t>(right_y),
      static_cast<uint8_t>(left_trigger), static_cast<uint8_t>(right_trigger));
}

extern "C" JNIEXPORT void JNICALL
Java_com_rr6_recomp_Rr6Activity_rex_1sdl_1set_1touch_1gamepad_1state(
    JNIEnv*, jclass, jshort buttons, jshort left_x, jshort left_y, jshort right_x, jshort right_y,
    jbyte left_trigger, jbyte right_trigger) {
  rex_sdl_set_touch_gamepad_state(static_cast<uint16_t>(buttons), left_x, left_y, right_x, right_y,
                                  static_cast<uint8_t>(left_trigger),
                                  static_cast<uint8_t>(right_trigger));
}
