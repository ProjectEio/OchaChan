package dev.ocha;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.io.File;

/** Lifecycle contract implemented by plugin-supplied Android UI delegates. */
public interface PluginActivityDelegate {
    void onCreate(Activity activity, File pluginDir, Bundle savedInstanceState);
    default void onStart() {}
    default void onResume() {}
    default void onPause() {}
    default void onStop() {}
    default void onDestroy() {}
    default void onWindowFocusChanged(boolean hasFocus) {}
    default void onConfigurationChanged(Configuration config) {}
    default void onLowMemory() {}
    default boolean onTouchEvent(MotionEvent event) { return false; }
    default boolean dispatchKeyEvent(KeyEvent event) { return false; }
    default void onBackPressed() {}
    default void onActivityResult(int requestCode, int resultCode, Intent data) {}
    default File getObbDir() { return null; }
    default File[] getObbDirs() { return null; }
}
