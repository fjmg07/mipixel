package com.mipixel.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

/** Dibuja los iconos con la forma y el color elegidos en ajustes. */
final class Icons {
    static final String[] SHAPES = {"Círculo", "Squircle", "Cuadrado redondeado", "Gota"};

    static Drawable shaped(Context context, SharedPreferences prefs, Drawable source, int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        if (source instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable icon = (AdaptiveIconDrawable) source;
            canvas.clipPath(shape(prefs.getInt("shape", 0), size));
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
            source.setBounds(0, 0, size, size);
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
