package com.mipixel.launcher;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Pantalla de bienvenida en tres pasos. */
public class WelcomeActivity extends Activity {
    private SharedPreferences prefs;
    private LinearLayout root;
    private int step;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        step = state == null ? 0 : state.getInt("step");
        getWindow().setDecorFitsSystemWindows(false);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.surface));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(i.left + dp(28), i.top + dp(24), i.right + dp(28), i.bottom + dp(20));
            return insets;
        });
        setContentView(root);
        boolean night = (getResources().getConfiguration().uiMode & 0x30) == 0x20;
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(night ? 0 : light, light);
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("step", step);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    public void onBackPressed() {
        if (step > 0) { step--; render(); } else finishWelcome();
    }

    private void render() {
        root.removeAllViews();
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));

        ImageView logo = new ImageView(this);
        logo.setImageDrawable(getDrawable(R.drawable.ic_launcher));
        content.addView(logo, new LinearLayout.LayoutParams(dp(112), dp(112)));

        if (step == 0) {
            title(content, "Te damos la bienvenida a MiPixel",
                    "Un inicio limpio, con widgets, carpetas y los colores de tu fondo.");
            button(root, "Empezar", true, () -> { step = 1; render(); });
        } else if (step == 1) {
            title(content, "Elige tu estilo", "Podrás cambiarlo cuando quieras en Ajustes.");
            boolean themed = prefs.getBoolean("themed", true);
            button(content, "Iconos con tus colores" + (themed ? "  ✓" : ""), themed,
                    () -> set("themed", true));
            button(content, "Iconos originales" + (themed ? "" : "  ✓"), !themed,
                    () -> set("themed", false));
            button(root, "Siguiente", true, () -> { step = 2; render(); });
        } else {
            boolean ready = Home.isDefault(this);
            title(content, ready ? "¡Todo listo!" : "Un último paso", ready
                    ? "MiPixel ya es tu pantalla de inicio.\n\nDesliza arriba para ver tus apps. "
                    + "Mantén pulsado un hueco vacío para personalizar."
                    : "Elige MiPixel como launcher predeterminado para poder usarlo.");
            if (ready) {
                button(root, "Ir al inicio", true, this::finishWelcome);
            } else {
                button(root, "Usar MiPixel por defecto", true, () -> Home.request(this));
                button(root, "Más tarde", false, this::finishWelcome);
            }
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == Home.REQUEST && !Home.isDefault(this)) Home.openSettings(this);
    }

    private void set(String key, boolean value) {
        prefs.edit().putBoolean(key, value)
                .putInt("stamp", prefs.getInt("stamp", 0) + 1).apply();
        render();
    }

    private void finishWelcome() {
        prefs.edit().putBoolean("welcomed", true).apply();
        finish();
    }

    private void title(LinearLayout parent, String head, String body) {
        TextView h = new TextView(this);
        h.setText(head);
        h.setTextSize(30);
        h.setGravity(Gravity.CENTER);
        h.setTextColor(getColor(R.color.on_surface));
        h.setPadding(0, dp(28), 0, dp(14));
        parent.addView(h);
        TextView b = new TextView(this);
        b.setText(body);
        b.setTextSize(16);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(getColor(R.color.on_surface));
        b.setPadding(0, 0, 0, dp(24));
        parent.addView(b);
    }

    private void button(LinearLayout parent, String label, boolean filled, Runnable action) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(getColor(filled ? R.color.on_pill : R.color.on_surface));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(getColor(filled ? R.color.pill : R.color.card));
        shape.setCornerRadius(dp(28));
        t.setBackground(shape);
        t.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(56));
        lp.setMargins(0, dp(5), 0, dp(5));
        parent.addView(t, lp);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
