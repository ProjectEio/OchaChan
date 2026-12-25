package dev.ocha;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.res.loader.ResourcesLoader;
import android.content.res.loader.ResourcesProvider;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.system.Os;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowManager;

import dalvik.system.DexClassLoader;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.regex.Pattern;

/** Generic isolated Activity host for plugin-provided Android delegates. */
public final class PluginHostActivity extends Activity {
    private static final String TAG = "PluginHost";
    private static final Pattern ENGINE_ID = Pattern.compile("[a-z][a-z0-9_-]{0,59}");
    private static final Pattern CLASS_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_.]*");

    private PluginActivityDelegate delegate;
    private File nativeDir;
    private File resourcesApk;
    private boolean killOnFinish;
    private String resourcesPackage;
    private Resources wrappedResources;

    private static File resolveBelowDir(File root, String relative) throws IOException {
        if (relative == null || relative.isEmpty() || relative.equals(".")) {
            return root;
        }
        if (relative.contains("\\") || relative.contains(":") || relative.indexOf('\0') >= 0) {
            throw new IOException("无效的插件路径");
        }
        for (String part : relative.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                throw new IOException("无效的插件路径");
            }
        }
        File target = new File(root, relative).getCanonicalFile();
        if (!target.toPath().startsWith(root.toPath())) {
            throw new IOException("插件路径越界");
        }
        return target;
    }

    private boolean isTrustedPlugin(File pluginDir) {
        File proof = new File(pluginDir, ".ocha-proof");
        if (proof.isFile()) return true;
        SharedPreferences prefs = getSharedPreferences("ocha.prefs", MODE_PRIVATE);
        if (prefs.contains("ocha.developer")) {
            return prefs.getBoolean("ocha.developer", false);
        }
        SharedPreferences legacy = getSharedPreferences("FlutterSharedPreferences", MODE_PRIVATE);
        return legacy.getBoolean("flutter.ocha.developer", false);
    }

    // Android 14+ (API 34) requires dynamically loaded dex files to be read-only.
    private File stageReadOnlyDex(String engine, File sourceDex) throws Exception {
        long sourceSize = sourceDex.length();
        long sourceMtime = sourceDex.lastModified();
        if (!sourceDex.isFile() || sourceSize <= 0 || sourceSize > (32L << 20)) {
            throw new IOException("插件 DEX 无效");
        }
        File cacheDir = new File(getCodeCacheDir(), "plugin-dex");
        if (!cacheDir.isDirectory() && !cacheDir.mkdirs()) {
            throw new IOException("无法创建插件缓存目录");
        }
        File target = new File(cacheDir, engine + "-" + sourceSize + "-" + sourceMtime + ".dex");
        if (target.isFile() && target.length() == sourceSize && !target.canWrite()) {
            return target;
        }
        File temp = File.createTempFile("dex-", ".tmp", cacheDir);
        try {
            Files.copy(sourceDex.toPath(), temp.toPath(), StandardCopyOption.REPLACE_EXISTING);
            temp.setReadable(true, false);
            temp.setWritable(false, false);
            Os.chmod(temp.getAbsolutePath(), 0444);
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp.toPath());
        }
        target.setWritable(false, false);
        Os.chmod(target.getAbsolutePath(), 0444);
        File[] existing = cacheDir.listFiles();
        if (existing != null) {
            String prefix = engine + "-";
            for (File f : existing) {
                if (!f.equals(target) && f.getName().startsWith(prefix)) {
                    f.delete();
                }
            }
        }
        return target;
    }

    private void attachResources(File resApk) throws IOException {
        if (!resApk.isFile()) throw new IOException("缺少插件资源包: " + resApk.getName());
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(resApk, ParcelFileDescriptor.MODE_READ_ONLY)) {
            ResourcesLoader loader = new ResourcesLoader();
            loader.addProvider(ResourcesProvider.loadFromApk(fd));
            getResources().addLoaders(loader);
            getApplicationContext().getResources().addLoaders(loader);
        }
        resourcesApk = resApk;
    }

    private void fail(Throwable error) {
        if (isFinishing() || isDestroyed()) return;
        Log.e(TAG, "Plugin launch failed", error);
        String msg = error.getMessage();
        setResult(RESULT_CANCELED, new Intent().putExtra("error", msg == null ? error.toString() : msg));
        finish();
    }

    @Override
    public String getPackageCodePath() {
        return resourcesApk != null ? resourcesApk.getAbsolutePath() : super.getPackageCodePath();
    }

    @Override
    public String getPackageResourcePath() {
        return resourcesApk != null ? resourcesApk.getAbsolutePath() : super.getPackageResourcePath();
    }

    @Override
    public ApplicationInfo getApplicationInfo() {
        ApplicationInfo base = super.getApplicationInfo();
        if (nativeDir == null) return base;
        ApplicationInfo copy = new ApplicationInfo(base);
        copy.nativeLibraryDir = nativeDir.getAbsolutePath();
        return copy;
    }

    @Override
    public Resources getResources() {
        Resources base = super.getResources();
        if (resourcesPackage == null || resourcesPackage.isEmpty() || base == null) {
            return base;
        }
        if (wrappedResources == null || wrappedResources.getAssets() != base.getAssets()) {
            final String pkg = resourcesPackage;
            final String hostPkg = getPackageName();
            wrappedResources = new Resources(base.getAssets(), base.getDisplayMetrics(), base.getConfiguration()) {
                @Override
                public int getIdentifier(String name, String defType, String defPackage) {
                    int id = super.getIdentifier(name, defType, defPackage);
                    if (id == 0 && (defPackage == null || defPackage.equals(hostPkg))) {
                        id = super.getIdentifier(name, defType, pkg);
                    }
                    return id;
                }
            };
        }
        return wrappedResources;
    }

    @Override
    public File getObbDir() {
        File dir = delegate != null ? delegate.getObbDir() : null;
        return dir != null ? dir : super.getObbDir();
    }

    @Override
    public File[] getObbDirs() {
        File[] dirs = delegate != null ? delegate.getObbDirs() : null;
        return dirs != null ? dirs : super.getObbDirs();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE;
        getWindow().setAttributes(lp);
        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
        try {
            String engine = getIntent().getStringExtra("engine");
            if (engine == null || !ENGINE_ID.matcher(engine).matches()) {
                throw new IOException("无效的插件 ID");
            }
            File home = getFilesDir().getCanonicalFile();
            File pluginDir = new File(home, "code/plugins/" + engine).getCanonicalFile();
            if (!pluginDir.isDirectory() || !pluginDir.toPath().startsWith(new File(home, "code/plugins").toPath())) {
                throw new IOException("找不到插件目录: " + engine);
            }
            if (!isTrustedPlugin(pluginDir)) {
                throw new IOException("插件未签名，请在设置中开启开发者模式");
            }
            File descriptor = GameFiles.below(pluginDir, "android/player.properties");
            Properties props = new Properties();
            try (InputStreamReader reader = new InputStreamReader(new FileInputStream(descriptor), StandardCharsets.UTF_8)) {
                props.load(reader);
            }
            String className = props.getProperty("class", "").trim();
            if (className.isEmpty() || !CLASS_NAME.matcher(className).matches()) {
                throw new IOException("无效的插件入口类");
            }
            String dexRel = props.getProperty("dex", "android/classes.dex").trim();
            String nativeRel = props.getProperty("native_dir", ".").trim();
            String resRel = props.getProperty("resources", "").trim();
            resourcesPackage = props.getProperty("resources_package", "").trim();
            killOnFinish = Boolean.parseBoolean(props.getProperty("kill_on_finish", "false").trim());

            nativeDir = resolveBelowDir(pluginDir, nativeRel);
            if (!nativeDir.isDirectory()) throw new IOException("插件运行库目录不存在");

            if (!resRel.isEmpty()) {
                attachResources(resolveBelowDir(pluginDir, resRel));
                wrappedResources = null;
            }
            File dex = stageReadOnlyDex(engine, resolveBelowDir(pluginDir, dexRel));
            DexClassLoader loader = new DexClassLoader(
                    dex.getAbsolutePath(), null, nativeDir.getAbsolutePath(), getClassLoader());
            Class<?> target = loader.loadClass(className);
            Object instance = target.getDeclaredConstructor().newInstance();
            if (!(instance instanceof PluginActivityDelegate created)) {
                throw new IOException("插件入口未实现 PluginActivityDelegate");
            }
            delegate = created;
            delegate.onCreate(this, pluginDir, savedInstanceState);
        } catch (Throwable error) {
            fail(error);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (delegate != null) delegate.onStart();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (delegate != null) delegate.onResume();
    }

    @Override
    protected void onPause() {
        if (delegate != null) delegate.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (delegate != null) delegate.onStop();
        super.onStop();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (delegate != null) delegate.onWindowFocusChanged(hasFocus);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (delegate != null) delegate.onConfigurationChanged(newConfig);
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (delegate != null) delegate.onLowMemory();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return (delegate != null && delegate.onTouchEvent(event)) || super.onTouchEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return (delegate != null && delegate.dispatchKeyEvent(event)) || super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (delegate != null) delegate.onBackPressed();
        else super.onBackPressed();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (delegate != null) delegate.onActivityResult(requestCode, resultCode, data);
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    protected void onDestroy() {
        if (delegate != null) {
            delegate.onDestroy();
            delegate = null;
        }
        super.onDestroy();
        if (isFinishing() && killOnFinish) {
            Process.killProcess(Process.myPid());
        }
    }
}
