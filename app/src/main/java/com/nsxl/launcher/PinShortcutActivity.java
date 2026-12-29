package com.nsxl.launcher;

import android.app.Activity;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.os.Bundle;
import android.widget.Toast;

/**
 * Android sends "Add to Home screen" requests (from Chrome, Maps, Spotify, any app) to the home app.
 * When NSXL is the home app, this accepts them and the shortcut becomes a tile on NSXL's Home.
 */
public class PinShortcutActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            LauncherApps la = getSystemService(LauncherApps.class);
            LauncherApps.PinItemRequest req = la.getPinItemRequest(getIntent());
            if (req != null && req.isValid() && req.getRequestType() == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) {
                ShortcutInfo si = req.getShortcutInfo();
                if (si != null && req.accept()) {
                    String id = Shortcuts.add(this, si);
                    CharSequence label = si.getShortLabel() != null ? si.getShortLabel() : "Shortcut";
                    Toast.makeText(this, "Added " + label + " to NSXL", Toast.LENGTH_SHORT).show();
                    MainActivity m = MainActivity.current;
                    if (m != null) m.js("window.onShortcutAdded&&window.onShortcutAdded(" + org.json.JSONObject.quote(id) + ")");
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't add that shortcut", Toast.LENGTH_SHORT).show();
        }
        finish();
    }
}
