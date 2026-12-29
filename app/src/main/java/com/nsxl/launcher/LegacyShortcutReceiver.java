package com.nsxl.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;

/** The old way apps added home screen shortcuts (com.android.launcher.action.INSTALL_SHORTCUT). */
public class LegacyShortcutReceiver extends BroadcastReceiver {
    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context c, Intent in) {
        try {
            Intent target = in.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT);
            if (target == null) return;
            String name = in.getStringExtra(Intent.EXTRA_SHORTCUT_NAME);
            Bitmap icon = in.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON);
            String id = Shortcuts.addLegacy(c, name, target, icon);
            MainActivity m = MainActivity.current;
            if (m != null) m.js("window.onShortcutAdded&&window.onShortcutAdded(" + org.json.JSONObject.quote(id) + ")");
        } catch (Exception ignored) { }
    }
}
