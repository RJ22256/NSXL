package com.nsxl.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Process;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Shortcuts from Android's home screen, kept as tiles in NSXL: the ones apps offer when you
 * long-press their icon (a chat, a playlist, a new tab) and the ones pinned with "Add to Home screen".
 * Each one is an entry in the app list with an id like  sc:com.app:1a2b3c.
 * Android only lets the default home app open these, so NSXL needs to be the home app.
 */
final class Shortcuts {

    private static final String KEY = "osShortcuts";

    private Shortcuts() { }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("launcher", Context.MODE_PRIVATE); }

    static JSONArray all(Context c) {
        try { return new JSONArray(prefs(c).getString(KEY, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    private static void save(Context c, JSONArray a) { prefs(c).edit().putString(KEY, a.toString()).apply(); }

    static String idFor(String pkg, String sid) {
        return "sc:" + pkg + ":" + Integer.toHexString((pkg + "/" + sid).hashCode());
    }

    static JSONObject find(Context c, String id) {
        JSONArray a = all(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && id.equals(o.optString("id"))) return o;
        }
        return null;
    }

    static File iconFile(Context c, String id) {
        File dir = new File(c.getFilesDir(), "shortcut-icons");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, id.replaceAll("[^A-Za-z0-9._]", "_") + ".png");
    }

    /** The shortcut's own icon, or its app's icon if it has none. */
    static Drawable icon(Context c, String id) throws PackageManager.NameNotFoundException {
        File f = iconFile(c, id);
        if (f.exists()) {
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (b != null) return new BitmapDrawable(c.getResources(), b);
        }
        JSONObject o = find(c, id);
        String pkg = o != null ? o.optString("pkg") : "";
        return c.getPackageManager().getApplicationIcon(pkg);
    }

    private static void saveIcon(Context c, String id, Drawable d) {
        if (d == null) return;
        try {
            int s = 256;
            Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            Rect old = d.copyBounds();
            d.setBounds(0, 0, s, s);
            d.draw(cv);
            d.setBounds(old);
            try (FileOutputStream out = new FileOutputStream(iconFile(c, id))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
            b.recycle();
        } catch (Exception ignored) { }
    }

    private static void put(Context c, JSONObject entry) {
        JSONArray a = all(c), out = new JSONArray();
        String id = entry.optString("id");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !id.equals(o.optString("id"))) out.put(o);
        }
        out.put(entry);
        save(c, out);
    }

    /** Keeps a shortcut: pinned shortcuts stay openable even if the app later drops it from its list. */
    static String add(Context c, ShortcutInfo si) throws Exception {
        LauncherApps la = c.getSystemService(LauncherApps.class);
        String pkg = si.getPackage(), sid = si.getId(), id = idFor(pkg, sid);
        CharSequence label = si.getShortLabel() != null ? si.getShortLabel() : si.getLongLabel();
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("pkg", pkg);
        o.put("sid", sid);
        o.put("label", label != null ? label.toString() : pkg);
        o.put("added", System.currentTimeMillis());
        put(c, o);
        try { saveIcon(c, id, la.getShortcutIconDrawable(si, c.getResources().getDisplayMetrics().densityDpi)); } catch (Exception ignored) { }
        repin(c, pkg);
        return id;
    }

    /** Older apps add shortcuts with a broadcast that carries an intent instead. */
    static String addLegacy(Context c, String label, Intent target, Bitmap bmp) throws Exception {
        String uri = target.toUri(Intent.URI_INTENT_SCHEME);
        String pkg = target.getPackage() != null ? target.getPackage() : target.getComponent() != null ? target.getComponent().getPackageName() : "intent";
        String id = idFor(pkg, uri);
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("pkg", pkg);
        o.put("intent", uri);
        o.put("label", label != null ? label : pkg);
        o.put("added", System.currentTimeMillis());
        put(c, o);
        if (bmp != null) saveIcon(c, id, new BitmapDrawable(c.getResources(), bmp));
        return id;
    }

    static void remove(Context c, String id) {
        JSONObject gone = find(c, id);
        JSONArray a = all(c), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !id.equals(o.optString("id"))) out.put(o);
        }
        save(c, out);
        //noinspection ResultOfMethodCallIgnored
        iconFile(c, id).delete();
        if (gone != null && gone.has("sid")) repin(c, gone.optString("pkg"));
    }

    /** Tells Android which of this app's shortcuts NSXL keeps pinned. */
    private static void repin(Context c, String pkg) {
        try {
            LauncherApps la = c.getSystemService(LauncherApps.class);
            if (!la.hasShortcutHostPermission()) return;
            List<String> ids = new ArrayList<>();
            JSONArray a = all(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && pkg.equals(o.optString("pkg")) && o.has("sid")) ids.add(o.optString("sid"));
            }
            la.pinShortcuts(pkg, ids, Process.myUserHandle());
        } catch (Exception ignored) { }
    }

    /** Entries for the page's app list. */
    static void appendTo(Context c, JSONArray arr) {
        JSONArray a = all(c);
        PackageManager pm = c.getPackageManager();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String pkg = o.optString("pkg");
            if (!o.has("intent")) { try { pm.getPackageInfo(pkg, 0); } catch (Exception e) { continue; } }   // its app was uninstalled
            try {
                JSONObject e = new JSONObject();
                String id = o.optString("id");
                e.put("pkg", id);
                e.put("label", o.optString("label"));
                e.put("shortcut", true);
                e.put("of", pkg);
                String app = pkg;
                try { app = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); } catch (Exception ignored) { }
                e.put("ofLabel", app);
                e.put("game", false);
                e.put("installed", o.optLong("added"));
                e.put("cover", Storage.coverFile(c, id).exists() || Storage.coverVideoFile(c, id).exists() || Storage.coverAnimFile(c, id).exists());
                e.put("coverVideo", Storage.coverVideoFile(c, id).exists());
                arr.put(e);
            } catch (Exception ignored) { }
        }
    }

    /** Opens a kept shortcut. Returns null, or a short reason it couldn't. */
    static String launch(Activity act, String id, Rect from, Bundle opts) {
        JSONObject o = find(act, id);
        if (o == null) return "This shortcut is gone";
        try {
            if (o.has("intent")) {
                Intent i = Intent.parseUri(o.optString("intent"), Intent.URI_INTENT_SCHEME);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                act.startActivity(i, opts);
                return null;
            }
            LauncherApps la = act.getSystemService(LauncherApps.class);
            if (!la.hasShortcutHostPermission()) return "Set NSXL as your home app to open shortcuts";
            la.startShortcut(o.optString("pkg"), o.optString("sid"), from, opts, Process.myUserHandle());
            return null;
        } catch (Exception e) {
            return "Can't open this shortcut";
        }
    }

    /** Every app's shortcuts, for the picker: [{pkg, label, shortcuts:[{sid, label, added}]}], or {"home":false}. */
    static String available(Context c) {
        try {
            LauncherApps la = c.getSystemService(LauncherApps.class);
            if (!la.hasShortcutHostPermission()) return "{\"home\":false}";
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
            q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST | LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
            List<ShortcutInfo> list = la.getShortcuts(q, Process.myUserHandle());
            if (list == null) list = Collections.emptyList();
            PackageManager pm = c.getPackageManager();
            JSONObject byPkg = new JSONObject();
            for (ShortcutInfo si : list) {
                if (!si.isEnabled() || si.getPackage().equals(c.getPackageName())) continue;
                JSONObject app = byPkg.optJSONObject(si.getPackage());
                if (app == null) {
                    app = new JSONObject();
                    app.put("pkg", si.getPackage());
                    String l = si.getPackage();
                    try { l = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(si.getPackage(), 0))); } catch (Exception ignored) { }
                    app.put("label", l);
                    app.put("shortcuts", new JSONArray());
                    byPkg.put(si.getPackage(), app);
                }
                CharSequence label = si.getShortLabel() != null ? si.getShortLabel() : si.getLongLabel();
                JSONObject s = new JSONObject();
                s.put("sid", si.getId());
                s.put("label", label != null ? label.toString() : si.getId());
                s.put("added", find(c, idFor(si.getPackage(), si.getId())) != null);
                app.getJSONArray("shortcuts").put(s);
            }
            JSONArray out = new JSONArray();
            for (java.util.Iterator<String> it = byPkg.keys(); it.hasNext(); ) out.put(byPkg.get(it.next()));
            return new JSONObject().put("home", true).put("apps", out).toString();
        } catch (Exception e) {
            return "{\"home\":false}";
        }
    }

    /** Adds one of an app's shortcuts from the picker. */
    static String addFromApp(Context c, String pkg, String sid) {
        try {
            LauncherApps la = c.getSystemService(LauncherApps.class);
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
            q.setPackage(pkg);
            q.setShortcutIds(Collections.singletonList(sid));
            q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST | LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
            List<ShortcutInfo> list = la.getShortcuts(q, Process.myUserHandle());
            if (list == null || list.isEmpty()) return "";
            return add(c, list.get(0));
        } catch (Exception e) {
            return "";
        }
    }
}
