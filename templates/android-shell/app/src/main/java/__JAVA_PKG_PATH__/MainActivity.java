package __APP_ID__;

import com.google.androidgamesdk.GameActivity;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * GameActivity host for the Rust cdylib, plus the PackageManager bridge.
 *
 * GameActivity (not NativeActivity) is required: eframe's accesskit feature is a hard
 * `compile_error!` with android-native-activity, and NativeActivity has no soft keyboard / IME,
 * so a panel + text-entry app would be unusable.
 *
 * `android.app.lib_name` in AndroidManifest.xml is "main", which must match
 * `[lib] name = "main"` in the Rust crate.
 */
public class MainActivity extends GameActivity {

    static {
        System.loadLibrary("main");
    }

    /** Probed by id as well as listed: this ROM's getInstalledPackages hides named peers. */
    private static final String[] PROBE_PACKAGES = {
            "ai.storyteller.photocraft",
            "ai.storyteller.vectorcraft",
            "ai.storyteller.filmcraft",
            "ai.storyteller.lightcraft",
            "ai.storyteller.printcraft",
            "ai.storyteller.pdfcraft",
            "ai.storyteller.effectcraft",
            "ai.storyteller.designcraft",
            "ai.storyteller.wordcraft",
            "ai.storyteller.deckcraft",
            "ai.storyteller.soundcraft",
            "ai.storyteller.gridcraft",
            "ai.storyteller.cadcraft",
            "ai.storyteller.figcraft",
            "ai.storyteller.artcraftlauncher",
            "ai.storyteller.solidcraft",
            "io.tangencylabs.solidcraft",
            "ai.storyteller.solvecraft",
            "ai.storyteller.mailcraft",
            "work.mailcraft.android",
            "io.github.billsecond.mailcraft",
            "com.alientechsoftware.notecraft",

    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // GameActivity starts the native thread inside super.onCreate(), and the Rust detection
        // reads this snapshot there; write it first so the very first cold start sees installs.
        writeInstalledApps();
        super.onCreate(savedInstanceState);
        watchLaunchRequests();
    }

    @Override
    protected void onResume() {
        super.onResume();
        writeInstalledApps();
    }

    /** Writes `<package id>\t<version name>` lines atomically into files/installed-apps.txt. */
    private void writeInstalledApps() {
        PackageManager pm = getPackageManager();
        Set<String> seen = new LinkedHashSet<>();
        for (String name : PROBE_PACKAGES) {
            try {
                PackageInfo info = pm.getPackageInfo(name, 0);
                seen.add(name + "\t" + (info.versionName == null ? "" : info.versionName));
            } catch (PackageManager.NameNotFoundException ignored) {
                // not installed
            }
        }
        for (PackageInfo info : pm.getInstalledPackages(0)) {
            String name = info.packageName;
            if (name == null || !name.startsWith("ai.storyteller.")) continue;
            seen.add(name + "\t" + (info.versionName == null ? "" : info.versionName));
        }
        StringBuilder out = new StringBuilder();
        for (String line : seen) out.append(line).append('\n');

        File file = new File(getFilesDir(), "installed-apps.txt");
        File tmp = new File(getFilesDir(), "installed-apps.txt.tmp");
        try (FileOutputStream w = new FileOutputStream(tmp)) {
            w.write(out.toString().getBytes(StandardCharsets.UTF_8));
            w.getFD().sync();
        } catch (Exception e) {
            android.util.Log.w("ArtCraft", "could not write installed-apps.txt", e);
            return;
        }
        if (!tmp.renameTo(file)) {
            android.util.Log.w("ArtCraft", "could not rename installed-apps.txt.tmp");
            return;
        }
        android.util.Log.i("ArtCraft", "installed snapshot: " + seen.size() + " packages in " + file);
    }

    /** Polls the Rust-written request file and starts the named Android package. */
    private void watchLaunchRequests() {
        final File request = new File(getFilesDir(), "launch-request.txt");
        Thread t = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    return;
                }
                if (!request.isFile()) continue;
                String pkg;
                try {
                    pkg = new String(Files.readAllBytes(request.toPath()), StandardCharsets.UTF_8).trim();
                } catch (Exception e) {
                    continue;
                }
                //noinspection ResultOfMethodCallIgnored
                request.delete();
                if (pkg.isEmpty()) continue;
                runOnUiThread(() -> startTargetPackage(pkg));
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private void startTargetPackage(String target) {
        try {
            PackageManager pm = getPackageManager();
            Intent launch = pm.getLaunchIntentForPackage(target);
            if (launch == null) {
                Intent query = new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(target);
                List<ResolveInfo> activities = pm.queryIntentActivities(query, 0);
                if (!activities.isEmpty()) {
                    String cls = activities.get(0).activityInfo.name;
                    launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                            .setComponent(new ComponentName(target, cls));
                }
            }
            if (launch == null) {
                android.util.Log.w("ArtCraft", "no launchable activity for " + target);
                android.widget.Toast.makeText(this, target + " 没有可启动的界面",
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
            android.util.Log.i("ArtCraft", "launched " + target);
        } catch (Exception e) {
            android.util.Log.e("ArtCraft", "failed to launch " + target, e);
            android.widget.Toast.makeText(this, "无法启动 " + target + ": " + e,
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
