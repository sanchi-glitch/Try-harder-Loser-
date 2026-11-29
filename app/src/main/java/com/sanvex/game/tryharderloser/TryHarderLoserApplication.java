package com.sanvex.game.tryharderloser;

import android.app.Application;
import android.util.Log;
import com.google.android.gms.games.PlayGamesSdk;

/**
 * Application entry point for Try Harder, Loser.
 * Initializes Google Play Games Services SDK v2 immediately on app startup
 * as required by the Play Games Services v2 lifecycle specification.
 */
public class TryHarderLoserApplication extends Application {

    private static final String TAG = "TryHarderLoserApp";

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            PlayGamesSdk.initialize(this);
        } catch (Throwable t) {
            // Gracefully degrade on devices without Google Play Services so gameplay never crashes.
            Log.w(TAG, "PlayGamesSdk.initialize failed gracefully: " + t.getMessage());
        }
    }
}
