package de.technofrikus.rahmen;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.UserManager;
import android.view.WindowManager;

/**
 * Schwarzes Bild beim Einschalten. Android startet MainActivity erst, wenn der Nutzer entsperrt ist, und zeigt bis
 * dahin sonst seinen eigenen weißen Platzhalter (FallbackHome). Beendet sich, sobald MainActivity übernehmen kann.
 */
public final class BlackHome extends Activity {
    private static final long CHECK_MS = 100;

    private final Handler ui = new Handler();
    private final Runnable check = this::check;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
    }

    @Override
    protected void onResume() {
        super.onResume();
        check();
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(check);
        super.onPause();
    }

    private void check() {
        ComponentName home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .resolveActivity(getPackageManager());
        if (getSystemService(UserManager.class).isUserUnlocked() && home != null
                && !home.getClassName().equals(BlackHome.class.getName())) {
            finish(); // Android startet danach den eigentlichen Startbildschirm
        } else {
            ui.postDelayed(check, CHECK_MS);
        }
    }
}
