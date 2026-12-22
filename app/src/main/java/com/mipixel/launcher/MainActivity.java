package com.mipixel.launcher;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.speech.RecognizerIntent;
import android.view.Window;
import android.widget.ImageView;
import java.util.function.IntConsumer;
import android.app.SearchManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.SizeF;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
    private static final int HOME_MAX = 20, DOCK_MAX = 5;

    private static class App {
        String key, label;
        ComponentName component;
        Drawable icon;
        List<App> folder; // null si es una app normal
        int position;     // posición de la carpeta en la lista de inicio
    }

    private static final int REQ_BIND = 2, REQ_CONFIG = 3;
    private AppWidgetHost widgetHost;
    private AppWidgetManager widgetManager;
    private LinearLayout widgetList;
    private ScrollView widgetScroll;
    private boolean touchInWidgets;
    private Dialog folderDialog;

    private final List<App> all = new ArrayList<>();
    private final Map<String, App> byKey = new HashMap<>();
    private final AppAdapter homeAdapter = new AppAdapter(true);
    private final AppAdapter dockAdapter = new AppAdapter(true);
    private final AppAdapter drawerAdapter = new AppAdapter(false);

    private SharedPreferences prefs;
    private LauncherApps launcherApps;
    private LinearLayout home, drawer;
    private GridView drawerGrid, dock, favoritesGrid;
    private TextClock date;
    private View searchBar;
    private int settingsStamp;
    private TextView banner;
    private EditText search;
    private GestureDetector gestures;
    private boolean drawerWasAtTop;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        launcherApps = getSystemService(LauncherApps.class);
        getWindow().setDecorFitsSystemWindows(false);
        widgetHost = new AppWidgetHost(this, 1024);
        widgetManager = AppWidgetManager.getInstance(this);
        settingsStamp = prefs.getInt("stamp", 0);
        setContentView(buildUi());
        loadApps();
        if (!prefs.getBoolean("seeded", false)) seedDock();
        if (!prefs.getBoolean("seededHome", false)) seedHome();
        refresh();
        showWidgets();
        launcherApps.registerCallback(callback);
        if (!prefs.getBoolean("welcomed", false)) {
            startActivity(new Intent(this, WelcomeActivity.class));
        }
        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || touchInWidgets || Math.abs(vy) < Math.abs(vx)) return false;
                float dy = b.getY() - a.getY();
                if (drawer.getVisibility() == View.VISIBLE) {
                    if (dy > dp(100) && drawerWasAtTop) { showDrawer(false); return true; }
                } else if (dy < -dp(80)) {
                    showDrawer(true); return true;
                } else if (dy > dp(80) && prefs.getBoolean("swipeDown", true)) {
                    expandNotifications(); return true;
                }
                return false;
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        banner.setVisibility(Home.isDefault(this) ? View.GONE : View.VISIBLE);
        // Los ajustes cambiaron: se reconstruye la pantalla.
        if (settingsStamp != prefs.getInt("stamp", 0)) recreate();
    }

    @Override
    protected void onStart() {
        super.onStart();
        widgetHost.startListening();
    }

    @Override
    protected void onStop() {
        widgetHost.stopListening();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        launcherApps.unregisterCallback(callback);
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        showDrawer(false);
    }

    @Override
    public void onBackPressed() {
        if (drawer.getVisibility() == View.VISIBLE) showDrawer(false);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            drawerWasAtTop = !drawerGrid.canScrollVertically(-1);
            Rect area = new Rect();
            touchInWidgets = drawer.getVisibility() != View.VISIBLE && widgetScroll.isShown() && widgetScroll.getGlobalVisibleRect(area)
                    && area.contains((int) ev.getRawX(), (int) ev.getRawY());
        }
        if (gestures.onTouchEvent(ev)) ev.setAction(MotionEvent.ACTION_CANCEL);
        return super.dispatchTouchEvent(ev);
    }

    // ---------- Interfaz ----------

    private View buildUi() {
        FrameLayout root = new FrameLayout(this);

        home = column();
        date = new TextClock(this);
        date.setFormat12Hour("EEEE, d MMM");
        date.setFormat24Hour("EEEE, d MMM");
        date.setTextSize(22);
        date.setTextColor(Color.WHITE);
        date.setShadowLayer(8, 0, 2, 0x99000000);
        date.setPadding(dp(28), dp(28), dp(28), dp(16));
        date.setOnClickListener(v -> start(Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)));
        home.addView(date);

        banner = new TextView(this);
        banner.setText("Toca aquí para usar MiPixel como launcher predeterminado");
        banner.setTextSize(14);
        banner.setTextColor(getColor(R.color.on_pill));
        banner.setBackground(rounded(R.color.pill, 24));
        banner.setPadding(dp(20), dp(14), dp(20), dp(14));
        banner.setOnClickListener(v -> Home.request(this));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.setMargins(dp(16), 0, dp(16), dp(12));
        home.addView(banner, bp);

        widgetList = column();
        widgetScroll = new ScrollView(this);
        widgetScroll.addView(widgetList);
        home.addView(widgetScroll, new LinearLayout.LayoutParams(-1, 0, 1));

        GridView favorites = grid(homeAdapter, 4);
        favoritesGrid = favorites;
        home.addView(favorites, new LinearLayout.LayoutParams(-1, 0, 1));
        dock = grid(dockAdapter, DOCK_MAX);
        LinearLayout.LayoutParams dp1 = new LinearLayout.LayoutParams(-1, -2);
        dp1.setMargins(dp(8), 0, dp(8), 0);
        home.addView(dock, dp1);

        LinearLayout bar = new LinearLayout(this);
        searchBar = bar;
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(rounded(R.color.pill, 32));
        bar.addView(icon(R.drawable.ic_search));
        TextView hint = new TextView(this);
        hint.setText("Buscar");
        hint.setTextSize(16);
        hint.setTextColor(getColor(R.color.on_pill));
        bar.addView(hint, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView mic = icon(R.drawable.ic_mic);
        mic.setContentDescription("Búsqueda por voz");
        mic.setOnClickListener(v -> start(new Intent(RecognizerIntent.ACTION_WEB_SEARCH)));
        bar.addView(mic);
        bar.setOnClickListener(v -> start(new Intent(Intent.ACTION_WEB_SEARCH)
                .putExtra(SearchManager.QUERY, "")));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(58));
        lp.setMargins(dp(16), dp(8), dp(16), dp(12));
        home.addView(bar, lp);
        home.setOnLongClickListener(v -> { showSettings(); return true; });
        favorites.setOnTouchListener(emptySpaceLongPress(favorites));

        drawer = column();
        drawer.setBackground(sheetShape());
        drawer.setVisibility(View.GONE);
        drawer.setClickable(true);
        drawer.addView(handle());
        search = new EditText(this);
        search.setHint("Buscar aplicaciones");
        search.setSingleLine(true);
        search.setTextColor(getColor(R.color.on_pill));
        search.setHintTextColor(getColor(R.color.on_pill));
        search.setPadding(dp(24), 0, dp(24), 0);
        search.setBackground(rounded(R.color.pill, 28));
        search.setImeOptions(EditorInfo.IME_ACTION_GO);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { filter(s.toString()); }
        });
        search.setOnEditorActionListener((v, action, event) -> {
            if (drawerAdapter.items.isEmpty()) return false;
            launch(drawerAdapter.items.get(0));
            return true;
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(56));
        sp.setMargins(dp(16), dp(4), dp(16), dp(8));
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.addView(search, new LinearLayout.LayoutParams(0, dp(56), 1));
        TextView gear = new TextView(this);
        gear.setText("⚙");
        gear.setTextSize(24);
        gear.setGravity(Gravity.CENTER);
        gear.setTextColor(getColor(R.color.on_pill));
        gear.setBackground(rounded(R.color.pill, 28));
        gear.setContentDescription("Ajustes de MiPixel");
        gear.setOnClickListener(v -> start(new Intent(this, SettingsActivity.class)));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(56), dp(56));
        gp.setMarginStart(dp(8));
        searchRow.addView(gear, gp);
        drawer.addView(searchRow, sp);
        drawerGrid = grid(drawerAdapter, 4);
        drawerGrid.setVerticalScrollBarEnabled(true);
        drawer.addView(drawerGrid, new LinearLayout.LayoutParams(-1, 0, 1));

        root.addView(home);
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-1, -1);
        root.addView(drawer, dl);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            home.setPadding(i.left, i.top, i.right, i.bottom);
            drawer.setPadding(i.left, 0, i.right, i.bottom);
            dl.topMargin = i.top;
            drawer.setLayoutParams(dl);
            return insets;
        });
        applyColumns();
        return root;
    }

    private ImageView icon(int resource) {
        ImageView image = new ImageView(this);
        image.setImageResource(resource);
        image.setColorFilter(getColor(R.color.on_pill));
        image.setPadding(dp(18), dp(17), dp(18), dp(17));
        image.setLayoutParams(new LinearLayout.LayoutParams(dp(60), dp(58)));
        return image;
    }

    private GradientDrawable sheetShape() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(getColor(R.color.surface));
        float r = dp(32);
        d.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return d;
    }

    private View handle() {
        View v = new View(this);
        v.setBackground(rounded(R.color.pill, 2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36), dp(4));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, dp(12), 0, dp(12));
        v.setLayoutParams(lp);
        return v;
    }

    private void applyColumns() {
        favoritesGrid.setNumColumns(prefs.getInt("columns", 4));
        drawerGrid.setNumColumns(prefs.getInt("drawerColumns", 4));
        date.setVisibility(prefs.getBoolean("showDate", true) ? View.VISIBLE : View.GONE);
        dock.setVisibility(prefs.getBoolean("showDock", true) ? View.VISIBLE : View.GONE);
        searchBar.setVisibility(prefs.getBoolean("showBar", true) ? View.VISIBLE : View.GONE);
        drawer.getBackground().setAlpha(255 * prefs.getInt("drawerOpacity", 100) / 100);
    }

    /** Hoja inferior redondeada: se usa para todos los menús. */
    private Dialog sheet(String title, View content) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = column();
        card.setBackground(sheetShape());
        card.setPadding(dp(12), 0, dp(12), dp(24));
        card.addView(handle());
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(20);
        heading.setTextColor(getColor(R.color.on_surface));
        heading.setPadding(dp(16), dp(4), dp(16), dp(12));
        card.addView(heading);
        card.addView(content);
        dialog.setContentView(card);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        dialog.show();
        window.setLayout(-1, -2);
        return dialog;
    }

    private void options(String title, String[] items, IntConsumer chosen) {
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        Dialog dialog = sheet(title, scroll);
        for (int n = 0; n < items.length; n++) {
            final int which = n;
            TextView row = new TextView(this);
            row.setText(items[n]);
            row.setTextSize(16);
            row.setTextColor(getColor(R.color.on_surface));
            row.setPadding(dp(20), dp(16), dp(20), dp(16));
            row.setBackground(rounded(R.color.card, 20));
            row.setOnClickListener(v -> { dialog.dismiss(); chosen.accept(which); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, dp(2), 0, dp(2));
            list.addView(row, lp);
        }
    }

    /** Pulsación larga en el hueco libre de la cuadrícula de inicio. */
    private View.OnTouchListener emptySpaceLongPress(GridView grid) {
        GestureDetector d = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public void onLongPress(MotionEvent e) {
                if (grid.pointToPosition((int) e.getX(), (int) e.getY()) == GridView.INVALID_POSITION) {
                    showSettings();
                }
            }
        });
        return (v, e) -> { d.onTouchEvent(e); return false; };
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private GridView grid(AppAdapter adapter, int columns) {
        GridView g = new GridView(this);
        g.setNumColumns(columns);
        g.setAdapter(adapter);
        g.setVerticalSpacing(dp(8));
        g.setSelector(android.R.color.transparent);
        g.setVerticalScrollBarEnabled(false);
        return g;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(getColor(color));
        d.setCornerRadius(dp(radius));
        return d;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void showDrawer(boolean show) {
        drawer.animate().cancel();
        if (show) {
            drawer.setVisibility(View.VISIBLE);
            drawer.setTranslationY(getResources().getDisplayMetrics().heightPixels);
            drawer.animate().translationY(0).setDuration(280)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(2)).start();
            home.animate().alpha(0).setDuration(200).start();
        } else {
            getSystemService(InputMethodManager.class)
                    .hideSoftInputFromWindow(search.getWindowToken(), 0);
            search.setText("");
            search.clearFocus();
            drawerGrid.setSelection(0);
            drawer.setVisibility(View.GONE);
            home.animate().alpha(1).setDuration(150).start();
        }
    }

    // ---------- Aplicaciones ----------

    private void loadApps() {
        all.clear();
        byKey.clear();
        for (LauncherActivityInfo info : launcherApps.getActivityList(null, Process.myUserHandle())) {
            if (info.getComponentName().getClassName().equals(getClass().getName())) continue;
            App app = new App();
            app.component = info.getComponentName();
            app.key = app.component.flattenToString();
            app.label = info.getLabel().toString();
            app.icon = shaped(Icons.load(this, info));
            all.add(app);
            byKey.put(app.key, app);
        }
        Collator collator = Collator.getInstance();
        all.sort((a, b) -> collator.compare(a.label, b.label));
    }

    /** Recorta los iconos adaptativos en círculo, como en Pixel. */
    private Drawable shaped(Drawable source) {
        return Icons.shaped(this, prefs, source, iconPx());
    }

    private int iconPx() {
        return dp(56 * prefs.getInt("iconSize", 100) / 100);
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private void filter(String query) {
        String q = plain(query.trim());
        List<App> result = new ArrayList<>();
        for (App app : all) if (plain(app.label).contains(q)) result.add(app);
        drawerAdapter.set(result);
    }

    private List<String> saved(String name) {
        List<String> list = new ArrayList<>();
        for (String s : prefs.getString(name, "").split("\n")) {
            if (byKey.containsKey(s)) list.add(s);
        }
        return list;
    }

    private void save(String name, List<String> list) {
        prefs.edit().putString(name, TextUtils.join("\n", list)).apply();
    }

    private void seedDock() {
        List<String> keys = new ArrayList<>();
        Intent[] wanted = {
                new Intent(Intent.ACTION_DIAL),
                new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
                new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)};
        for (Intent intent : wanted) {
            ResolveInfo r = getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (r == null) continue;
            for (App app : all) {
                if (app.component.getPackageName().equals(r.activityInfo.packageName)) {
                    keys.add(app.key);
                    break;
                }
            }
        }
        save("dock", keys);
        prefs.edit().putBoolean("seeded", true).apply();
    }

    /** Primer arranque: algunas apps habituales para que el inicio no quede vacío. */
    private void seedHome() {
        if (homeEntries().isEmpty()) {
            List<String> used = saved("dock");
            List<String> keys = new ArrayList<>();
            String[] categories = {Intent.CATEGORY_APP_GALLERY, Intent.CATEGORY_APP_MARKET,
                    Intent.CATEGORY_APP_CALENDAR, Intent.CATEGORY_APP_MAPS,
                    Intent.CATEGORY_APP_EMAIL, Intent.CATEGORY_APP_CALCULATOR,
                    Intent.CATEGORY_APP_MUSIC};
            List<Intent> wanted = new ArrayList<>();
            for (String c : categories) {
                wanted.add(new Intent(Intent.ACTION_MAIN).addCategory(c));
            }
            wanted.add(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS));
            wanted.add(new Intent(android.provider.Settings.ACTION_SETTINGS));
            for (Intent intent : wanted) {
                ResolveInfo r = getPackageManager()
                        .resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
                if (r == null) continue;
                for (App app : all) {
                    if (app.component.getPackageName().equals(r.activityInfo.packageName)) {
                        if (!used.contains(app.key) && !keys.contains(app.key)) keys.add(app.key);
                        break;
                    }
                }
            }
            save("home", keys.subList(0, Math.min(8, keys.size())));
        }
        prefs.edit().putBoolean("seededHome", true).apply();
    }

    private void refresh() {
        List<App> h = new ArrayList<>(), d = new ArrayList<>();
        List<String> entries = homeEntries();
        for (int n = 0; n < entries.size(); n++) {
            String e = entries.get(n);
            h.add(e.startsWith("F|") ? folder(e, n) : byKey.get(e));
        }
        for (String k : saved("dock")) d.add(byKey.get(k));
        homeAdapter.set(h);
        dock.setNumColumns(Math.max(4, d.size()));
        dockAdapter.set(d);
        filter(search.getText().toString());
    }

    private void launch(App app) {
        try {
            launcherApps.startMainActivity(app.component, Process.myUserHandle(), null, null);
        } catch (RuntimeException e) {
            toast("No se pudo abrir " + app.label);
        }
        showDrawer(false);
    }

    private void appMenu(App app) {
        boolean inHome = homeEntries().contains(app.key);
        boolean inDock = saved("dock").contains(app.key);
        String[] items = {
                inHome ? "Quitar de inicio" : "Añadir a inicio",
                inDock ? "Quitar del dock" : "Añadir al dock",
                "Información de la app",
                "Desinstalar",
                "Mover a carpeta"};
        options(app.label, items, which -> {
            if (folderDialog != null) folderDialog.dismiss();
            if (which == 4) chooseFolder(app);
            else if (which == 0) toggle("home", app, HOME_MAX);
            else if (which == 1) toggle("dock", app, DOCK_MAX);
            else if (which == 2) launcherApps.startAppDetailsActivity(
                    app.component, Process.myUserHandle(), null, null);
            else start(new Intent(Intent.ACTION_DELETE,
                    Uri.parse("package:" + app.component.getPackageName())));
        });
    }

    private void toggle(String name, App app, int max) {
        List<String> list = name.equals("home") ? homeEntries() : saved(name);
        if (!list.remove(app.key)) {
            if (list.size() >= max) { toast("No caben más aplicaciones"); return; }
            list.add(app.key);
        }
        save(name, list);
        refresh();
    }

    // ---------- Carpetas ----------
    // Cada carpeta se guarda como una línea: F|nombre|app1,app2

    private List<String> homeEntries() {
        List<String> list = new ArrayList<>();
        for (String s : prefs.getString("home", "").split("\n")) {
            if (s.startsWith("F|") || byKey.containsKey(s)) list.add(s);
        }
        return list;
    }

    private static String folderName(String entry) {
        return entry.split("\\|", -1)[1];
    }

    private static List<String> folderKeys(String entry) {
        String keys = entry.split("\\|", -1)[2];
        return keys.isEmpty() ? new ArrayList<>()
                : new ArrayList<>(Arrays.asList(keys.split(",")));
    }

    private static String entry(String name, List<String> keys) {
        return "F|" + name + "|" + TextUtils.join(",", keys);
    }

    private App folder(String entry, int position) {
        App f = new App();
        f.label = folderName(entry);
        f.position = position;
        f.folder = new ArrayList<>();
        for (String k : folderKeys(entry)) if (byKey.containsKey(k)) f.folder.add(byKey.get(k));
        int size = iconPx(), mini = size * 36 / 100, gap = (size - mini * 2) * 3 / 10;
        int step = size - gap * 2 - mini;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        GradientDrawable background = rounded(R.color.pill, 18);
        background.setBounds(0, 0, size, size);
        background.draw(canvas);
        for (int n = 0; n < Math.min(4, f.folder.size()); n++) {
            int x = gap + (n % 2) * step, y = gap + (n / 2) * step;
            Drawable icon = f.folder.get(n).icon.getConstantState().newDrawable().mutate();
            icon.setBounds(x, y, x + mini, y + mini);
            icon.draw(canvas);
        }
        f.icon = new BitmapDrawable(getResources(), bitmap);
        return f;
    }

    private void openFolder(App f) {
        AppAdapter adapter = new AppAdapter(false);
        adapter.set(f.folder);
        GridView g = grid(adapter, 3);
        g.setPadding(dp(12), dp(12), dp(12), dp(12));
        folderDialog = sheet(f.label, g);
    }

    private void folderMenu(App f) {
        options(f.label, new String[]{"Cambiar nombre", "Deshacer carpeta"}, which -> {
            if (which == 0) {
                askName(f.label, name -> {
                    List<String> list = homeEntries();
                    list.set(f.position, entry(name, folderKeys(list.get(f.position))));
                    save("home", list);
                    refresh();
                });
            } else {
                List<String> list = homeEntries();
                List<String> keys = folderKeys(list.remove(f.position));
                list.addAll(f.position, keys);
                save("home", list);
                refresh();
            }
        });
    }

    private void chooseFolder(App app) {
        List<String> list = homeEntries();
        List<String> names = new ArrayList<>();
        List<Integer> positions = new ArrayList<>();
        for (int n = 0; n < list.size(); n++) {
            if (list.get(n).startsWith("F|")) {
                names.add(folderName(list.get(n)));
                positions.add(n);
            }
        }
        names.add("Nueva carpeta…");
        names.add("Sacar de las carpetas");
        options("Mover " + app.label, names.toArray(new String[0]), which -> {
            if (which < positions.size()) moveTo(app, positions.get(which), null);
            else if (which == positions.size()) askName("Carpeta", n -> moveTo(app, -1, n));
            else moveTo(app, -2, null);
        });
    }

    /** target: posición de una carpeta, -1 carpeta nueva, -2 dejar suelta en inicio. */
    private void moveTo(App app, int target, String newName) {
        List<String> list = homeEntries();
        if (target >= 0) {
            List<String> keys = folderKeys(list.get(target));
            if (!keys.contains(app.key)) keys.add(app.key);
            list.set(target, entry(folderName(list.get(target)), keys));
        }
        // Quitar la app de donde estuviera
        for (int n = 0; n < list.size(); n++) {
            String e = list.get(n);
            if (n == target) continue;
            if (e.startsWith("F|")) {
                List<String> keys = folderKeys(e);
                keys.remove(app.key);
                list.set(n, entry(folderName(e), keys));
            } else if (e.equals(app.key)) {
                list.set(n, "");
            }
        }
        list.removeIf(e -> e.isEmpty() || (e.startsWith("F|") && folderKeys(e).isEmpty()));
        if (target == -1) list.add(entry(newName, Collections.singletonList(app.key)));
        else if (target == -2) list.add(app.key);
        save("home", list);
        refresh();
    }

    private interface NameResult { void accept(String name); }

    private void askName(String current, NameResult result) {
        LinearLayout form = column();
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(current);
        input.selectAll();
        input.setTextColor(getColor(R.color.on_surface));
        form.addView(input);
        TextView button = new TextView(this);
        button.setText("Guardar");
        button.setGravity(Gravity.CENTER);
        button.setTextColor(getColor(R.color.on_pill));
        button.setBackground(rounded(R.color.pill, 24));
        form.addView(button, new LinearLayout.LayoutParams(-1, dp(48)));
        Dialog dialog = sheet("Nombre de la carpeta", form);
        button.setOnClickListener(v -> {
            String name = input.getText().toString().replace("|", "").replace("\n", "").trim();
            dialog.dismiss();
            result.accept(name.isEmpty() ? "Carpeta" : name);
        });
    }

    // ---------- Widgets ----------

    private List<Integer> widgetIds() {
        List<Integer> ids = new ArrayList<>();
        for (String s : prefs.getString("widgets", "").split(",")) {
            if (!s.isEmpty()) ids.add(Integer.parseInt(s));
        }
        return ids;
    }

    private void saveWidgets(List<Integer> ids) {
        prefs.edit().putString("widgets", TextUtils.join(",", ids)).apply();
        showWidgets();
    }

    private void showWidgets() {
        widgetList.removeAllViews();
        for (int id : widgetIds()) {
            AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(id);
            if (info == null) continue;
            AppWidgetHostView view = widgetHost.createView(this, id, info);
            int height = prefs.getInt("height" + id,
                    Math.max(110, Math.min(300, Math.round(info.minHeight
                            / getResources().getDisplayMetrics().density))));
            float width = getResources().getConfiguration().screenWidthDp - 24;
            view.updateAppWidgetSize(new Bundle(),
                    Collections.singletonList(new SizeF(width, height)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(height));
            lp.setMargins(dp(12), 0, dp(12), dp(8));
            widgetList.addView(view, lp);
        }
        widgetScroll.setVisibility(widgetList.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    private void pickWidget() {
        List<AppWidgetProviderInfo> providers = widgetManager.getInstalledProviders();
        PackageManager pm = getPackageManager();
        Map<AppWidgetProviderInfo, String> names = new HashMap<>();
        for (AppWidgetProviderInfo p : providers) {
            String app = p.provider.getPackageName();
            try {
                app = pm.getApplicationLabel(pm.getApplicationInfo(app, 0)).toString();
            } catch (PackageManager.NameNotFoundException ignored) {
                // Se muestra el nombre del paquete.
            }
            names.put(p, app + " · " + p.loadLabel(pm));
        }
        List<AppWidgetProviderInfo> sorted = new ArrayList<>(providers);
        sorted.sort((a, b) -> names.get(a).compareToIgnoreCase(names.get(b)));
        String[] labels = new String[sorted.size()];
        for (int n = 0; n < labels.length; n++) labels[n] = names.get(sorted.get(n));
        options("Añadir widget", labels, which -> {
            AppWidgetProviderInfo info = sorted.get(which);
            int id = widgetHost.allocateAppWidgetId();
            prefs.edit().putInt("pending", id).apply();
            if (widgetManager.bindAppWidgetIdIfAllowed(id, info.provider)) {
                configureWidget(id);
            } else {
                startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider), REQ_BIND);
            }
        });
    }

    private void configureWidget(int id) {
        AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(id);
        boolean optional = info != null && (info.widgetFeatures
                & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0;
        if (info != null && info.configure != null && !optional) {
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIG, null);
                return;
            } catch (ActivityNotFoundException | SecurityException e) {
                toast("No se puede configurar este widget");
            }
        }
        addWidget(id);
    }

    private void addWidget(int id) {
        List<Integer> ids = widgetIds();
        ids.add(id);
        saveWidgets(ids);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == Home.REQUEST && !Home.isDefault(this)) Home.openSettings(this);
        if (request != REQ_BIND && request != REQ_CONFIG) return;
        int id = prefs.getInt("pending", -1);
        if (id == -1) return;
        if (result != RESULT_OK) widgetHost.deleteAppWidgetId(id);
        else if (request == REQ_BIND) configureWidget(id);
        else addWidget(id);
    }

    private void manageWidgets() {
        List<Integer> ids = widgetIds();
        if (ids.isEmpty()) { toast("No hay widgets"); return; }
        String[] labels = new String[ids.size()];
        for (int n = 0; n < labels.length; n++) {
            AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(ids.get(n));
            labels[n] = info == null ? "Widget no disponible" : info.loadLabel(getPackageManager());
        }
        options("Mis widgets", labels, which -> {
            int id = ids.get(which);
            options(labels[which], new String[]{"Más grande", "Más pequeño", "Quitar"}, action -> {
                if (action == 2) {
                    widgetHost.deleteAppWidgetId(id);
                    ids.remove(Integer.valueOf(id));
                    prefs.edit().remove("height" + id).apply();
                } else {
                    int height = prefs.getInt("height" + id, 180) + (action == 0 ? 60 : -60);
                    prefs.edit().putInt("height" + id,
                            Math.max(80, Math.min(480, height))).apply();
                }
                saveWidgets(ids);
            });
        });
    }

    // ---------- Ajustes ----------

    private void showSettings() {
        String[] items = {
                "Ajustes de MiPixel",
                "Añadir widget",
                "Cambiar o quitar widgets",
                "Cambiar fondo de pantalla"};
        options("Inicio", items, which -> {
            if (which == 0) start(new Intent(this, SettingsActivity.class));
            else if (which == 1) pickWidget();
            else if (which == 2) manageWidgets();
            else start(Intent.createChooser(
                    new Intent(Intent.ACTION_SET_WALLPAPER), "Fondo de pantalla"));
        });
    }

    private void expandNotifications() {
        try {
            Object bar = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager")
                    .getMethod("expandNotificationsPanel").invoke(bar);
        } catch (Exception ignored) {
            // El sistema no lo permite: se usa la barra de estado normal.
        }
    }

    private void start(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            toast("No disponible en este teléfono");
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private final LauncherApps.Callback callback = new LauncherApps.Callback() {
        private void reload() { loadApps(); refresh(); }
        public void onPackageAdded(String p, UserHandle u) { reload(); }
        public void onPackageRemoved(String p, UserHandle u) { reload(); }
        public void onPackageChanged(String p, UserHandle u) { reload(); }
        public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { reload(); }
        public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { reload(); }
    };

    private class AppAdapter extends BaseAdapter {
        final List<App> items = new ArrayList<>();
        private final boolean onWallpaper;

        AppAdapter(boolean onWallpaper) { this.onWallpaper = onWallpaper; }

        void set(List<App> apps) {
            items.clear();
            items.addAll(apps);
            notifyDataSetChanged();
        }

        public int getCount() { return items.size(); }
        public Object getItem(int i) { return items.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int i, View recycled, ViewGroup parent) {
            TextView v = (TextView) recycled;
            if (v == null) {
                v = new TextView(MainActivity.this);
                v.setGravity(Gravity.CENTER_HORIZONTAL);
                v.setTextSize(12);
                v.setMaxLines(1);
                v.setEllipsize(TextUtils.TruncateAt.END);
                v.setCompoundDrawablePadding(dp(6));
                v.setPadding(dp(2), dp(8), dp(2), dp(8));
                if (onWallpaper) {
                    v.setTextColor(Color.WHITE);
                    v.setShadowLayer(6, 0, 1, 0xCC000000);
                } else {
                    v.setTextColor(getColor(R.color.on_surface));
                }
            }
            App app = items.get(i);
            boolean inDock = parent == dock;
            app.icon.setBounds(0, 0, iconPx(), iconPx());
            v.setCompoundDrawables(null, app.icon, null, null);
            boolean showLabel = !inDock && prefs.getBoolean(
                    parent == favoritesGrid ? "homeLabels" : "drawerLabels", true);
            v.setTextSize(prefs.getInt("labelSize", 12));
            v.setText(showLabel ? app.label : "");
            v.setContentDescription(app.label);
            v.setOnClickListener(x -> {
                if (app.folder != null) { openFolder(app); return; }
                if (folderDialog != null) folderDialog.dismiss();
                launch(app);
            });
            v.setOnLongClickListener(x -> {
                if (app.folder != null) folderMenu(app); else appMenu(app);
                return true;
            });
            return v;
        }
    }
}
