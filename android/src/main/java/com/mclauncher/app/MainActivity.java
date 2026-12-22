package com.mclauncher.app;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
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

/** The launcher's home screen: player, version, memory and one INSTALL / PLAY button. */
public class MainActivity extends Activity {
    private static final int BG = 0xFF0F1210;
    private static final int CARD = 0xFF1A201C;
    private static final int FIELD = 0xFF252D28;
    private static final int ACCENT = 0xFF43A047;
    private static final int DISABLED = 0xFF3A453E;
    private static final int TEXT = 0xFFEAF2EA;
    private static final int SUB = 0xFF9AA89A;
    private static final int ERROR = 0xFFEF9A9A;

    private final ExecutorService bg = Executors.newSingleThreadExecutor();

    private SharedPreferences prefs;
    private Path gameDir;
    private GameInstaller installer;
    private boolean busy;

    private EditText nameInput;
    private Spinner versionSpinner;
    private SeekBar memBar;
    private TextView memLabel;
    private Button mainButton;
    private ProgressBar progress;
    private TextView percent;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        prefs = getSharedPreferences("mclauncher", MODE_PRIVATE);
        // App-specific external storage: no storage permission needed.
        gameDir = new File(getExternalFilesDir(null), ".minecraft").toPath();
        installer = new GameInstaller(gameDir, Os.androidArm64(), Collections.<String>emptySet());
        buildUi();
        loadVersions();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        bg.shutdownNow();
    }

    // ---------------------------------------------------------------- UI

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(SUB);
        t.setTextSize(11);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.12f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        lp.bottomMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private void styleSpinnerText(TextView t) {
        t.setTextColor(TEXT);
        t.setTextSize(16);
    }

    private ArrayAdapter<String> versionAdapter(List<String> items) {
        return new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView t = (TextView) super.getView(position, convertView, parent);
                styleSpinnerText(t);
                t.setPadding(dp(14), dp(12), dp(14), dp(12));
                return t;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView t = (TextView) super.getDropDownView(position, convertView, parent);
                styleSpinnerText(t);
                t.setBackgroundColor(FIELD);
                t.setPadding(dp(16), dp(14), dp(16), dp(14));
                return t;
            }
        };
    }

    private void buildUi() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(44), dp(20), dp(24));

        TextView title = new TextView(this);
        title.setText("MCLauncher");
        title.setTextColor(TEXT);
        title.setTextSize(30);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        content.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Minecraft Java Edition on Android");
        subtitle.setTextColor(SUB);
        subtitle.setTextSize(14);
        content.addView(subtitle);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(CARD, 18));
        card.setPadding(dp(18), dp(4), dp(18), dp(20));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(26);
        content.addView(card, cardLp);

        card.addView(label("PLAYER NAME"));
        nameInput = new EditText(this);
        nameInput.setText(prefs.getString("name", "Steve"));
        nameInput.setHint("Steve");
        nameInput.setTextColor(TEXT);
        nameInput.setHintTextColor(SUB);
        nameInput.setTextSize(16);
        nameInput.setSingleLine(true);
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT);
        nameInput.setBackground(rounded(FIELD, 12));
        nameInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.addView(nameInput);

        card.addView(label("VERSION"));
        versionSpinner = new Spinner(this);
        versionSpinner.setBackground(rounded(FIELD, 12));
        versionSpinner.setPopupBackgroundDrawable(rounded(FIELD, 12));
        versionSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                refreshButton();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
        card.addView(versionSpinner);

        memLabel = label("MEMORY");
        card.addView(memLabel);
        memBar = new SeekBar(this);
        memBar.setMax(8); // 1024 MB .. 3072 MB in steps of 256
        memBar.setProgress(prefs.getInt("memStep", 2));
        ColorStateList accent = ColorStateList.valueOf(ACCENT);
        memBar.setProgressTintList(accent);
        memBar.setThumbTintList(accent);
        memBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                updateMemLabel();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) { }

            @Override
            public void onStopTrackingTouch(SeekBar s) { }
        });
        card.addView(memBar);
        updateMemLabel();

        mainButton = new Button(this);
        mainButton.setTextColor(0xFFFFFFFF);
        mainButton.setTextSize(16);
        mainButton.setTypeface(Typeface.DEFAULT_BOLD);
        mainButton.setAllCaps(true);
        mainButton.setOnClickListener(v -> onMainClick());
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58));
        btnLp.topMargin = dp(22);
        content.addView(mainButton, btnLp);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(accent);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        pLp.topMargin = dp(18);
        content.addView(progress, pLp);

        percent = new TextView(this);
        percent.setTextColor(SUB);
        percent.setTextSize(12);
        percent.setGravity(Gravity.CENTER);
        percent.setVisibility(View.GONE);
        content.addView(percent);

        status = new TextView(this);
        status.setTextColor(SUB);
        status.setTextSize(13);
        status.setGravity(Gravity.CENTER);
        status.setText("Loading versions...");
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = dp(14);
        content.addView(status, sLp);

        TextView logLink = new TextView(this);
        logLink.setText("View last log");
        logLink.setTextColor(ACCENT);
        logLink.setTextSize(14);
        logLink.setGravity(Gravity.CENTER);
        logLink.setPadding(dp(8), dp(22), dp(8), dp(8));
        logLink.setOnClickListener(v -> {
            Intent i = new Intent(this, GameActivity.class);
            i.putExtra(GameActivity.EXTRA_VIEW_ONLY, true);
            i.putExtra(GameActivity.EXTRA_GAME_DIR, gameDir.toAbsolutePath().toString());
            startActivity(i);
        });
        content.addView(logLink);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        scroll.addView(content);
        setContentView(scroll);
        styleMainButton(false, "Loading...");
    }

    private void updateMemLabel() {
        memLabel.setText("MEMORY   " + memoryMb() + " MB");
    }

    private int memoryMb() {
        return 1024 + memBar.getProgress() * 256;
    }

    private void styleMainButton(boolean enabled, String text) {
        mainButton.setText(text);
        mainButton.setEnabled(enabled);
        mainButton.setBackground(rounded(enabled ? ACCENT : DISABLED, 16));
    }

    private void setStatus(String text, boolean error) {
        runOnUiThread(() -> {
            status.setText(text);
            status.setTextColor(error ? ERROR : SUB);
        });
    }

    // ---------------------------------------------------------------- logic

    private String selectedVersion() {
        Object o = versionSpinner.getSelectedItem();
        return o == null ? null : o.toString();
    }

    /** Shows PLAY if the selected version is installed, INSTALL otherwise. */
    private void refreshButton() {
        if (busy) return;
        String id = selectedVersion();
        if (id == null) {
            styleMainButton(false, "No version");
        } else if (installer.isInstalled(id)) {
            styleMainButton(true, "Play");
        } else {
            styleMainButton(true, "Install");
        }
    }

    private void loadVersions() {
        bg.execute(() -> {
            List<String> ids = new ArrayList<>();
            String error = null;
            try {
                VersionManifest m = installer.fetchManifest();
                for (VersionManifest.Entry e : m.versions) {
                    if ("release".equals(e.type)) ids.add(e.id);
                }
            } catch (Exception e) {
                error = "No internet: showing installed versions only";
                File[] dirs = gameDir.resolve("versions").toFile().listFiles();
                if (dirs != null) {
                    for (File d : dirs) {
                        if (installer.isInstalled(d.getName())) ids.add(d.getName());
                    }
                }
            }
            final String err = error;
            runOnUiThread(() -> {
                versionSpinner.setAdapter(versionAdapter(ids));
                int saved = ids.indexOf(prefs.getString("version", ""));
                if (saved >= 0) versionSpinner.setSelection(saved);
                refreshButton();
                if (ids.isEmpty()) {
                    status.setText("Could not load versions. Check your internet and reopen the app.");
                    status.setTextColor(ERROR);
                } else {
                    status.setText(err != null ? err : "Ready");
                    status.setTextColor(err != null ? ERROR : SUB);
                }
            });
        });
    }

    private void onMainClick() {
        if (busy) return;
        String id = selectedVersion();
        if (id == null) return;
        prefs.edit()
                .putString("name", nameInput.getText().toString().trim())
                .putString("version", id)
                .putInt("memStep", memBar.getProgress())
                .apply();
        if (installer.isInstalled(id)) {
            play(id);
        } else {
            install(id);
        }
    }

    private void install(final String id) {
        busy = true;
        styleMainButton(false, "Installing...");
        progress.setVisibility(View.VISIBLE);
        percent.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        percent.setText("");
        setStatus("Downloading Minecraft " + id, false);
        bg.execute(() -> {
            try {
                InstallResult r = installer.install(id, (stage, done, total) -> runOnUiThread(() -> {
                    progress.setMax(Math.max(total, 1));
                    progress.setProgress(done);
                    percent.setText(done + " / " + total + " files  (" + (total == 0 ? 100 : done * 100 / total) + "%)");
                }));
                NativesExtractor.extract(r.nativeJars, r.nativesDir);
                int major = javaMajor(r);
                setStatus("Unpacking Java " + major + " runtime...", false);
                RuntimeInstaller.ensure(this, major);
                setStatus("Minecraft " + id + " is ready", false);
            } catch (Exception e) {
                setStatus("Install failed: " + e.getMessage(), true);
            }
            runOnUiThread(() -> {
                busy = false;
                progress.setVisibility(View.GONE);
                percent.setVisibility(View.GONE);
                refreshButton();
            });
        });
    }

    private static int javaMajor(InstallResult r) {
        int m = r.meta.javaVersion != null ? r.meta.javaVersion.majorVersion : 8;
        return m >= 21 ? 21 : 17; // only these two runtimes are bundled for now
    }

    private void play(final String id) {
        final String typed = nameInput.getText().toString().trim();
        final String name = typed.isEmpty() ? "Steve" : typed;
        final int memory = memoryMb();
        Diag.reset(this);
        Diag.note(this, "Play pressed: version " + id + ", memory " + memory);
        bg.execute(() -> {
            try {
                InstallResult r = installer.resolveInstalled(id);
                Diag.note(this, "version resolved, " + r.classpath.size() + " classpath entries");
                LaunchOptions o = new LaunchOptions();
                o.os = Os.androidArm64();
                o.gameDir = gameDir;
                o.maxMemoryMb = memory;
                LaunchCommandBuilder.Parts parts = LaunchCommandBuilder.parts(r, Account.offline(name), o);

                Intent i = new Intent(this, GameActivity.class);
                i.putExtra(GameActivity.EXTRA_MAJOR, javaMajor(r));
                i.putExtra(GameActivity.EXTRA_JVM_ARGS, parts.jvmArgs.toArray(new String[0]));
                i.putExtra(GameActivity.EXTRA_MAIN, parts.mainClass);
                i.putExtra(GameActivity.EXTRA_APP_ARGS, parts.gameArgs.toArray(new String[0]));
                i.putExtra(GameActivity.EXTRA_GAME_DIR, gameDir.toAbsolutePath().toString());
                Diag.note(this, "built launch command: " + parts.jvmArgs.size() + " jvm args, main " + parts.mainClass);
                runOnUiThread(() -> {
                    Diag.note(this, "starting GameActivity");
                    startActivity(i);
                });
            } catch (Throwable e) {
                Diag.noteError(this, "play failed", e);
                Throwable root = e.getCause() != null ? e.getCause() : e;
                setStatus("Cannot start: " + root, true);
            }
        });
    }
}
