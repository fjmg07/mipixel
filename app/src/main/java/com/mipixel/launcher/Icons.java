package com.mipixel.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.DisplayMetrics;

/** Dibuja los iconos con la forma y el color elegidos en ajustes. */
final class Icons {
    static final String[] SHAPES = {"Círculo", "Squircle", "Cuadrado redondeado", "Gota"};

    /**
     * Lee el icono original de los recursos de la app. getIcon() en HyperOS/MIUI
     * puede devolverlo ya recortado por el tema, y entonces no se puede cambiar.
     */
    static Drawable load(Context context, LauncherActivityInfo info) {
        ActivityInfo activity = info.getActivityInfo();
        int id = activity.getIconResource();
        if (id != 0) {
            try {
                Resources resources = context.getPackageManager()
                        .getResourcesForApplication(activity.applicationInfo);
                Drawable icon = resources.getDrawableForDensity(
                        id, DisplayMetrics.DENSITY_XXXHIGH, null);
                if (icon != null) return icon;
            } catch (PackageManager.NameNotFoundException | Resources.NotFoundException e) {
                // Se usa el icono que entrega el sistema.
            }
        }
        return info.getIcon(0);
    }

    static Drawable shaped(Context context, SharedPreferences prefs, Drawable source, int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.clipPath(shape(prefs.getInt("shape", 0), size));
        if (source instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable icon = (AdaptiveIconDrawable) source;
            Drawable mono = null;
            if (Build.VERSION.SDK_INT >= 33 && prefs.getBoolean("themed", true)) {
                mono = icon.getMonochrome();
            }
            Drawable[] layers;
            if (mono != null) {
                canvas.drawColor(context.getColor(R.color.pill));
                mono = mono.mutate();
                mono.setTint(context.getColor(R.color.on_pill));
                layers = new Drawable[]{mono};
            } else {
                layers = new Drawable[]{icon.getBackground(), icon.getForeground()};
            }
            int extra = size / 4;
            for (Drawable layer : layers) {
                if (layer == null) continue;
                layer.setBounds(-extra, -extra, size + extra, size + extra);
                layer.draw(canvas);
            }
        } else {
            // Iconos antiguos: sobre fondo blanco para que también tengan la forma elegida.
            canvas.drawColor(Color.WHITE);
            int inset = size / 10;
            source.setBounds(inset, inset, size - inset, size - inset);
            source.draw(canvas);
        }
        return new BitmapDrawable(context.getResources(), bitmap);
    }

    private static Path shape(int type, int size) {
        Path path = new Path();
        float half = size / 2f;
        if (type == 1) {
            path.addRoundRect(0, 0, size, size, size * .38f, size * .38f, Path.Direction.CW);
        } else if (type == 2) {
            path.addRoundRect(0, 0, size, size, size * .22f, size * .22f, Path.Direction.CW);
        } else if (type == 3) {
            float small = size * .12f;
            path.addRoundRect(0, 0, size, size,
                    new float[]{half, half, half, half, small, small, half, half},
                    Path.Direction.CW);
        } else {
            path.addCircle(half, half, half, Path.Direction.CW);
        }
        return path;
    }
}
