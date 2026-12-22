package com.mipixel.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Process;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.List;
import java.util.function.IntConsumer;

public class SettingsActivity extends Activity {
    private SharedPreferences prefs;
    private LinearLayout page, preview;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        getWindow().setDecorFitsSystemWindows(false);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.surface));
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(16), dp(16), dp(32));
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return insets;
        });
        setContentView(scroll);
        boolean night = (getResources().getConfiguration().uiMode & 0x30) == 0x20;
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(night ? 0 : light, light);

        TextView title = text("Ajustes", 34);
        title.setPadding(dp(8), dp(24), 0, dp(20));
        page.addView(title);

        if (!Home.isDefault(this)) {
            action("⚠ Activar MiPixel: los cambios se ven en el inicio", () -> Home.request(this));
        }

        preview = new LinearLayout(this);
        preview.setGravity(Gravity.CENTER);
        preview.setPadding(0, dp(20), 0, dp(20));
        preview.setBackground(card(R.color.pill));
        page.addView(preview, new LinearLayout.LayoutParams(-1, -2));
        drawPreview();

        header("Iconos");
        toggle("Iconos temáticos", "themed", true);
        choice("Forma", "shape", Icons.SHAPES, new int[]{0, 1, 2, 3}, 0);
        slider("Tamaño de icono", "iconSize", 80, 115, 100, "%");
        slider("Tamaño del texto", "labelSize", 10, 15, 12, " sp");

        header("Pantalla de inicio");
        String[] columns = {"3 columnas", "4 columnas", "5 columnas"};
        choice("Cuadrícula", "columns", columns, new int[]{3, 4, 5}, 4);
        toggle("Nombres de las apps", "homeLabels", true);
        toggle("Fecha", "showDate", true);
        toggle("Dock", "showDock", true);
        toggle("Barra de búsqueda", "showBar", true);
        toggle("Deslizar abajo: notificaciones", "swipeDown", true);

        header("Cajón de apps");
        choice("Columnas", "drawerColumns", columns, new int[]{3, 4, 5}, 4);
        toggle("Nombres de las apps", "drawerLabels", true);
        slider("Opacidad del fondo", "drawerOpacity", 60, 100, 100, "%");

        header("Información");
        List<LauncherActivityInfo> installed = getSystemService(LauncherApps.class)
                .getActivityList(null, Process.myUserHandle());
        int adaptive = 0;
        for (LauncherActivityInfo info : installed) {
            if (Icons.load(this, info) instanceof android.graphics.drawable.AdaptiveIconDrawable) {
                adaptive++;
            }
        }
        action("MiPixel 4.1 · iconos adaptables: " + adaptive + " de " + installed.size(), () -> {});

        header("Sistema");
        action("Launcher predeterminado", () -> Home.request(this));
        action("Ver la bienvenida", () -> startActivity(new Intent(this, WelcomeActivity.class)));
        action("Cambiar fondo de pantalla", () -> startActivity(Intent.createChooser(
                new Intent(Intent.ACTION_SET_WALLPAPER), "Fondo de pantalla")));
    }

    private void changed() {
        prefs.edit().putInt("stamp", prefs.getInt("stamp", 0) + 1).apply();
        drawPreview();
    }

    private void drawPreview() {
        preview.removeAllViews();
        List<LauncherActivityInfo> apps = getSystemService(LauncherApps.class)
                .getActivityList(null, Process.myUserHandle());
        int size = dp(56 * prefs.getInt("iconSize", 100) / 100);
        for (int n = 0; n < Math.min(4, apps.size()); n++) {
            ImageView image = new ImageView(this);
            image.setImageDrawable(Icons.shaped(this, prefs, Icons.load(this, apps.get(n)), size));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMargins(dp(8), 0, dp(8), 0);
            preview.addView(image, lp);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, int size) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(getColor(R.color.on_surface));
        return t;
    }

    private GradientDrawable card(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(getColor(color));
        d.setCornerRadius(dp(24));
        return d;
    }

    private void header(String value) {
        TextView t = text(value, 14);
        t.setTextColor(getColor(R.color.accent));
        t.setPadding(dp(16), dp(24), 0, dp(8));
        page.addView(t);
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(64));
        r.setPadding(dp(20), dp(10), dp(20), dp(10));
        r.setBackground(card(R.color.card));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(2), 0, dp(2));
        page.addView(r, lp);
        return r;
    }

    private void toggle(String label, String key, boolean fallback) {
        LinearLayout r = row();
        r.addView(text(label, 16), new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(this);
        s.setChecked(prefs.getBoolean(key, fallback));
        s.setOnCheckedChangeListener((button, on) -> {
            prefs.edit().putBoolean(key, on).apply();
            changed();
        });
        r.addView(s);
        r.setOnClickListener(v -> s.toggle());
    }

    private void choice(String label, String key, String[] names, int[] values, int fallback) {
        LinearLayout r = row();
        r.addView(text(label, 16), new LinearLayout.LayoutParams(0, -2, 1));
        TextView current = text("", 14);
        current.setTextColor(getColor(R.color.accent));
        r.addView(current);
        IntConsumer show = value -> {
            for (int n = 0; n < values.length; n++) {
                if (values[n] == value) current.setText(names[n]);
            }
        };
        show.accept(prefs.getInt(key, fallback));
        r.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(label)
                .setItems(names, (dialog, which) -> {
                    prefs.edit().putInt(key, values[which]).apply();
                    show.accept(values[which]);
                    changed();
                }).show());
    }

    private void slider(String label, String key, int min, int max, int fallback, String unit) {
        LinearLayout r = row();
        r.setOrientation(LinearLayout.VERTICAL);
        r.setGravity(Gravity.START);
        TextView name = text(label + ": " + prefs.getInt(key, fallback) + unit, 16);
        r.addView(name);
        SeekBar bar = new SeekBar(this);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(prefs.getInt(key, fallback));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int value, boolean fromUser) {
                name.setText(label + ": " + value + unit);
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {
                prefs.edit().putInt(key, s.getProgress()).apply();
                changed();
            }
        });
        r.addView(bar, new LinearLayout.LayoutParams(-1, dp(40)));
    }

    private void action(String label, Runnable run) {
        LinearLayout r = row();
        r.addView(text(label, 16));
        r.setOnClickListener(v -> run.run());
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == Home.REQUEST && !Home.isDefault(this)) Home.openSettings(this);
    }
}
