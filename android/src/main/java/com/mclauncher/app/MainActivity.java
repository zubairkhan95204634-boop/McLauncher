package com.mclauncher.app;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import com.mclauncher.core.Account;
import com.mclauncher.core.GameInstaller;
import com.mclauncher.core.InstallResult;
import com.mclauncher.core.LaunchCommandBuilder;
import com.mclauncher.core.LaunchOptions;
import com.mclauncher.core.NativesExtractor;
import com.mclauncher.core.Os;
import com.mclauncher.core.model.VersionManifest;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Single-screen launcher: pick a version, install it, press Play. UI is built in code (no XML needed). */
public class MainActivity extends Activity {

    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final GameRuntime runtime = new StubGameRuntime();

    private Spinner versionSpinner;
    private EditText nameInput;
    private Button installButton;
    private Button playButton;
    private ProgressBar progressBar;
    private TextView status;

    private Path gameDir;
    private InstallResult installed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // App-specific external storage: no storage permission needed.
        gameDir = new File(getExternalFilesDir(null), ".minecraft").toPath();
        buildUi();
        loadVersions();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        bg.shutdownNow();
    }

    private void buildUi() {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("MCLauncher");
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        nameInput = new EditText(this);
        nameInput.setHint("Player name");
        nameInput.setText("Steve");
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT);
        root.addView(nameInput);

        versionSpinner = new Spinner(this);
        root.addView(versionSpinner);

        installButton = new Button(this);
        installButton.setText("Install / Verify");
        installButton.setEnabled(false);
        installButton.setOnClickListener(v -> install());
        root.addView(installButton);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        root.addView(progressBar);

        playButton = new Button(this);
        playButton.setText("Play");
        playButton.setEnabled(false);
        playButton.setOnClickListener(v -> play());
        root.addView(playButton);

        status = new TextView(this);
        status.setText("Loading version list...");
        status.setTextIsSelectable(true);
        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    private void loadVersions() {
        bg.execute(() -> {
            try {
                GameInstaller gi = new GameInstaller(gameDir, Os.androidArm64(), Collections.<String>emptySet());
                VersionManifest m = gi.fetchManifest();
                List<String> ids = new ArrayList<>();
                for (VersionManifest.Entry e : m.versions) {
                    if ("release".equals(e.type)) ids.add(e.id);
                }
                runOnUiThread(() -> {
                    versionSpinner.setAdapter(new ArrayAdapter<>(this,
                            android.R.layout.simple_spinner_dropdown_item, ids));
                    installButton.setEnabled(true);
                    status.setText("Pick a version and press Install.");
                });
            } catch (Exception e) {
                setStatus("Could not load versions: " + e.getMessage());
            }
        });
    }

    private void install() {
        final String id = (String) versionSpinner.getSelectedItem();
        if (id == null) return;
        installButton.setEnabled(false);
        playButton.setEnabled(false);
        bg.execute(() -> {
            try {
                GameInstaller gi = new GameInstaller(gameDir, Os.androidArm64(), Collections.<String>emptySet());
                InstallResult r = gi.install(id, (stage, done, total) -> runOnUiThread(() -> {
                    progressBar.setMax(total);
                    progressBar.setProgress(done);
                    status.setText("Installing " + id + " (" + stage + " " + done + "/" + total + ")");
                }));
                NativesExtractor.extract(r.nativeJars, r.nativesDir);
                installed = r;
                runOnUiThread(() -> {
                    installButton.setEnabled(true);
                    playButton.setEnabled(true);
                    status.setText(id + " is installed. Press Play.");
                });
            } catch (Exception e) {
                runOnUiThread(() -> installButton.setEnabled(true));
                setStatus("Install failed: " + e.getMessage());
            }
        });
    }

    private void play() {
        if (installed == null) return;
        String name = nameInput.getText().toString().trim();
        if (name.isEmpty()) name = "Steve";

        LaunchOptions o = new LaunchOptions();
        o.os = Os.androidArm64();
        o.gameDir = gameDir;
        o.javaPath = runtime.javaPath(this);
        o.maxMemoryMb = 1536;
        List<String> cmd = LaunchCommandBuilder.build(installed, Account.offline(name), o);

        if (!runtime.isReady(this)) {
            status.setText("Game files are ready, but the game runtime (JRE + LWJGL3 + GL bridge) "
                    + "is not integrated yet. The command that will be run:\n\n" + String.join(" ", cmd));
            return;
        }
        try {
            runtime.launch(this, cmd);
        } catch (Exception e) {
            status.setText("Launch failed: " + e.getMessage());
        }
    }

    private void setStatus(String text) {
        runOnUiThread(() -> status.setText(text));
    }
}
