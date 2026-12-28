package de.technofrikus.rahmen;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.util.Log;

/** Verbindung zur Hilfs-App in app/licht. Ohne sie bleibt die Beleuchtung bei mindestens 10 von 255. */
final class Backlight implements ServiceConnection {
    private static final int SET = 1;

    private final Context context;
    private final Runnable onChange;
    private Messenger service;

    /** onChange: Die Hilfs-App ist da oder weg, im UI-Thread. */
    Backlight(Context context, Runnable onChange) {
        this.context = context;
        this.onChange = onChange;
        Intent intent = new Intent().setClassName("de.technofrikus.licht", "de.technofrikus.licht.LightService");
        if (!context.bindService(intent, this, Context.BIND_AUTO_CREATE)) {
            Log.w("Rahmen", "Hilfs-App für die Beleuchtung fehlt");
        }
    }

    void stop() {
        service = null;
        context.unbindService(this);
    }

    boolean available() {
        return service != null;
    }

    /** 0 (ganz aus) bis 255. */
    void set(int level) {
        if (service != null) {
            try {
                service.send(Message.obtain(null, SET, level, 0));
            } catch (RemoteException e) {
                Log.w("Rahmen", "Beleuchtung: " + e);
            }
        }
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
        service = new Messenger(binder);
        onChange.run();
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        service = null;
        onChange.run();
    }
}
