package offline;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/** Tombol "GM" di atas layar game, dengan penggeser level, VIP, emas, dan berlian. */
public class Gm implements Application.ActivityLifecycleCallbacks {
    private static final String[] NAMES = {"Level", "VIP", "Emas", "Berlian", "Damage x", "Defense x"};
    private static final int[] MIN = {1, 0, 0, 0, 1, 1};
    private static final int[] MAX = {90, 12, 1000, 1000, 100, 100};
    private static final int[] STEP = {1, 1, 100000, 1000, 1, 1};
    private static final String TAG = "tombol-gm";

    static void start(Application app) {
        apply(app.getSharedPreferences("gm", 0));
        app.registerActivityLifecycleCallbacks(new Gm());
    }

    private static void apply(SharedPreferences p) {
        Server.gmLevel = p.getInt("Level", 1);
        Server.gmVip = p.getInt("VIP", 0);
        Server.gmMoney = p.getInt("Emas", 0);
        Server.gmDiamond = p.getInt("Berlian", 0);
        Server.gmDamage = p.getInt("Damage x", 1);
        Server.gmDefense = p.getInt("Defense x", 1);
    }

    @Override public void onActivityResumed(final Activity a) {
        View root = a.getWindow().getDecorView();
        if (root.findViewWithTag(TAG) != null) return;
        Button b = new Button(a);
        b.setTag(TAG);
        b.setText("GM");
        b.setAlpha(0.7f);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { open(a); }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        a.addContentView(b, lp);
    }

    private static void open(final Activity a) {
        final SharedPreferences prefs = a.getSharedPreferences("gm", 0);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(32, 16, 32, 16);
        final SeekBar[] bars = new SeekBar[NAMES.length];
        for (int i = 0; i < NAMES.length; i++) {
            final int k = i;
            final TextView label = new TextView(a);
            SeekBar bar = new SeekBar(a);
            bar.setMax(MAX[i] - MIN[i]);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int value, boolean user) {
                    label.setText(NAMES[k] + ": " + (long) (value + MIN[k]) * STEP[k]);
                }
                @Override public void onStartTrackingTouch(SeekBar s) { }
                @Override public void onStopTrackingTouch(SeekBar s) { }
            });
            label.setText(NAMES[i] + ": " + (long) MIN[i] * STEP[i]);
            bar.setProgress(prefs.getInt(NAMES[i], MIN[i] * STEP[i]) / STEP[i] - MIN[i]);
            bars[i] = bar;
            box.addView(label);
            box.addView(bar);
        }
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        new AlertDialog.Builder(a)
                .setTitle("Menu GM")
                .setView(scroll)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", (dialog, which) -> {
                    SharedPreferences.Editor e = prefs.edit();
                    for (int i = 0; i < NAMES.length; i++) {
                        e.putInt(NAMES[i], (bars[i].getProgress() + MIN[i]) * STEP[i]);
                    }
                    e.apply();
                    apply(prefs);
                    Toast.makeText(a, "Tersimpan. Tutup lalu buka lagi game-nya.", Toast.LENGTH_LONG).show();
                })
                .show();
    }

    @Override public void onActivityCreated(Activity a, Bundle b) { }
    @Override public void onActivityStarted(Activity a) { }
    @Override public void onActivityPaused(Activity a) { }
    @Override public void onActivityStopped(Activity a) { }
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
    @Override public void onActivityDestroyed(Activity a) { }
}
