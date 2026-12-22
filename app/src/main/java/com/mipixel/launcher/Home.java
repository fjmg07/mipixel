package com.mipixel.launcher;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.widget.Toast;

/** Todo lo relativo a ser el launcher predeterminado. */
final class Home {
    static final int REQUEST = 1;

    static boolean isDefault(Context context) {
        return context.getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_HOME);
    }

    static void request(Activity activity) {
        RoleManager roles = activity.getSystemService(RoleManager.class);
        if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !isDefault(activity)) {
            activity.startActivityForResult(
                    roles.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST);
        } else {
            openSettings(activity);
        }
    }

    /** Algunos Xiaomi ignoran el diálogo anterior: se abren los ajustes del sistema. */
    static void openSettings(Activity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, "Ve a Ajustes > Apps predeterminadas > Pantalla de inicio",
                    Toast.LENGTH_LONG).show();
        }
    }
}
