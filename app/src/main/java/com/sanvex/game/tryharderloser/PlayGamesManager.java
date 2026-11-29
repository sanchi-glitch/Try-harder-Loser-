package com.sanvex.game.tryharderloser;

import android.app.Activity;
import android.content.Intent;
import android.util.Log;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.games.AuthenticationResult;
import com.google.android.gms.games.GamesSignInClient;
import com.google.android.gms.games.PlayGames;
import com.google.android.gms.games.Player;
import java.util.Collections;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Native Google Play Games Services SDK v2 manager for Try Harder, Loser
 * (package: com.sanvex.game.tryharderloser, project ID: 855671602559).
 *
 * Handles:
 *  - Platform availability checks & silent/manual Play Games Services v2 authentication
 *  - Player profile lookup (playerId, displayName) when authenticated
 *  - Prepared, no-op-safe integration layer for Achievements & Leaderboards
 *    (only executes Play Console calls when real IDs are registered; zero invented IDs)
 *  - Graceful degradation whenever Play Games Services is unavailable or sign-in fails
 */
public final class PlayGamesManager {

    private static final String TAG = "PlayGamesManager";
    public static final int RC_ACHIEVEMENTS_UI = 9003;
    public static final int RC_LEADERBOARD_UI = 9004;

    /**
     * Map of internal game achievement keys -> real Play Console Achievement IDs.
     * Intentionally empty until real Achievement IDs are created in Google Play Console.
     */
    private static final Map<String, String> ACHIEVEMENT_IDS = Collections.emptyMap();

    /**
     * Map of internal game leaderboard keys -> real Play Console Leaderboard IDs.
     * Intentionally empty until real Leaderboard IDs are created in Google Play Console.
     */
    private static final Map<String, String> LEADERBOARD_IDS = Collections.emptyMap();

    public interface EventDispatcher {
        void dispatch(String eventName, String jsonPayload);
    }

    private final Activity activity;
    private final EventDispatcher eventDispatcher;

    private volatile boolean servicesAvailable = false;
    private volatile boolean authenticated = false;
    private volatile boolean authInProgress = false;
    private volatile String playerId = "";
    private volatile String displayName = "";
    private volatile String lastStatus = "idle";

    public PlayGamesManager(Activity activity, EventDispatcher eventDispatcher) {
        this.activity = activity;
        this.eventDispatcher = eventDispatcher;
        this.servicesAvailable = checkPlayServicesAvailable();
    }

    public boolean isPlayServicesAvailable() {
        return servicesAvailable;
    }

    public boolean isAuthenticated() {
        return authenticated;
    }

    public boolean hasConfiguredAchievements() {
        return !ACHIEVEMENT_IDS.isEmpty();
    }

    public boolean hasConfiguredLeaderboards() {
        return !LEADERBOARD_IDS.isEmpty();
    }

    public String getStatusJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("available", servicesAvailable);
            obj.put("authenticated", authenticated);
            obj.put("authInProgress", authInProgress);
            obj.put("playerId", playerId != null ? playerId : "");
            obj.put("displayName", displayName != null ? displayName : "");
            obj.put("status", lastStatus != null ? lastStatus : "idle");
            obj.put("achievementsConfigured", hasConfiguredAchievements());
            obj.put("leaderboardsConfigured", hasConfiguredLeaderboards());
        } catch (JSONException ignored) {
            // Static keys never fail
        }
        return obj.toString();
    }

    private boolean checkPlayServicesAvailable() {
        try {
            int code = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(activity);
            return code == ConnectionResult.SUCCESS;
        } catch (Throwable t) {
            Log.w(TAG, "Google Play Services availability check failed: " + t.getMessage());
            return false;
        }
    }

    /**
     * Performs Google Play Games Services v2 silent authentication check on launch.
     * Never blocks or interrupts gameplay if the user is not signed in or Play Services is unavailable.
     */
    public void authenticateSilently() {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        servicesAvailable = checkPlayServicesAvailable();
        if (!servicesAvailable) {
            authenticated = false;
            authInProgress = false;
            lastStatus = "unavailable";
            emitAuthChanged();
            return;
        }
        if (authInProgress) {
            return;
        }
        authInProgress = true;
        lastStatus = "checking";
        emitAuthChanged();

        try {
            GamesSignInClient signInClient = PlayGames.getGamesSignInClient(activity);
            signInClient.isAuthenticated().addOnCompleteListener(activity, task -> {
                authInProgress = false;
                if (task.isSuccessful()) {
                    AuthenticationResult result = task.getResult();
                    boolean isSignedIn = result != null && result.isAuthenticated();
                    handleAuthResult(isSignedIn, isSignedIn ? "authenticated" : "unauthenticated");
                } else {
                    Log.w(TAG, "Silent Play Games auth check failed", task.getException());
                    handleAuthResult(false, "error");
                }
            });
        } catch (Throwable t) {
            authInProgress = false;
            Log.w(TAG, "Silent Play Games auth exception: " + t.getMessage());
            handleAuthResult(false, "unavailable");
        }
    }

    /**
     * Triggers an explicit Google Play Games Services v2 sign-in flow when requested by the player.
     */
    public void signIn() {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        servicesAvailable = checkPlayServicesAvailable();
        if (!servicesAvailable) {
            authenticated = false;
            authInProgress = false;
            lastStatus = "unavailable";
            emitAuthChanged();
            return;
        }
        if (authInProgress) {
            return;
        }
        authInProgress = true;
        lastStatus = "signing_in";
        emitAuthChanged();

        try {
            GamesSignInClient signInClient = PlayGames.getGamesSignInClient(activity);
            signInClient.signIn().addOnCompleteListener(activity, task -> {
                authInProgress = false;
                if (task.isSuccessful()) {
                    AuthenticationResult result = task.getResult();
                    boolean isSignedIn = result != null && result.isAuthenticated();
                    handleAuthResult(isSignedIn, isSignedIn ? "authenticated" : "declined");
                } else {
                    Log.w(TAG, "Interactive Play Games sign-in failed", task.getException());
                    handleAuthResult(false, "error");
                }
            });
        } catch (Throwable t) {
            authInProgress = false;
            Log.w(TAG, "Interactive Play Games sign-in exception: " + t.getMessage());
            handleAuthResult(false, "unavailable");
        }
    }

    private void handleAuthResult(boolean isSignedIn, String status) {
        authenticated = isSignedIn;
        lastStatus = status;
        if (!isSignedIn) {
            playerId = "";
            displayName = "";
            emitAuthChanged();
            return;
        }
        fetchCurrentPlayer();
    }

    private void fetchCurrentPlayer() {
        try {
            PlayGames.getPlayersClient(activity)
                    .getCurrentPlayer()
                    .addOnCompleteListener(activity, task -> {
                        if (task.isSuccessful() && task.getResult() != null) {
                            Player player = task.getResult();
                            playerId = player.getPlayerId() != null ? player.getPlayerId() : "";
                            displayName = player.getDisplayName() != null ? player.getDisplayName() : "";
                        } else {
                            Log.w(TAG, "Failed to load current Play Games player profile", task.getException());
                        }
                        emitAuthChanged();
                    });
        } catch (Throwable t) {
            Log.w(TAG, "Player profile lookup failed gracefully: " + t.getMessage());
            emitAuthChanged();
        }
    }

    // -------------------------------------------------------------------------
    // Achievements Integration Layer (activates only when real Play Console IDs are configured)
    // -------------------------------------------------------------------------

    private String resolveAchievementId(String gameKey) {
        if (gameKey == null || gameKey.trim().isEmpty()) {
            return null;
        }
        String mapped = ACHIEVEMENT_IDS.get(gameKey.trim());
        return (mapped != null && !mapped.trim().isEmpty()) ? mapped.trim() : null;
    }

    public boolean unlockAchievement(String gameKey) {
        String playId = resolveAchievementId(gameKey);
        if (!authenticated || !servicesAvailable || playId == null) {
            return false;
        }
        try {
            PlayGames.getAchievementsClient(activity).unlock(playId);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "unlockAchievement failed gracefully: " + t.getMessage());
            return false;
        }
    }

    public boolean incrementAchievement(String gameKey, int steps) {
        String playId = resolveAchievementId(gameKey);
        if (!authenticated || !servicesAvailable || playId == null || steps <= 0) {
            return false;
        }
        try {
            PlayGames.getAchievementsClient(activity).increment(playId, steps);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "incrementAchievement failed gracefully: " + t.getMessage());
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    public boolean showAchievementsUI() {
        if (!authenticated || !servicesAvailable || !hasConfiguredAchievements()) {
            return false;
        }
        try {
            PlayGames.getAchievementsClient(activity)
                    .getAchievementsIntent()
                    .addOnSuccessListener(activity, intent -> launchIntentSafely(intent, RC_ACHIEVEMENTS_UI))
                    .addOnFailureListener(activity, e ->
                            Log.w(TAG, "Could not open Play Games achievements UI: " + e.getMessage()));
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "showAchievementsUI failed gracefully: " + t.getMessage());
            return false;
        }
    }

    // -------------------------------------------------------------------------
    // Leaderboards Integration Layer (activates only when real Play Console IDs are configured)
    // -------------------------------------------------------------------------

    private String resolveLeaderboardId(String gameKey) {
        if (gameKey == null || gameKey.trim().isEmpty()) {
            return null;
        }
        String mapped = LEADERBOARD_IDS.get(gameKey.trim());
        return (mapped != null && !mapped.trim().isEmpty()) ? mapped.trim() : null;
    }

    public boolean submitLeaderboardScore(String gameKey, long score) {
        String playId = resolveLeaderboardId(gameKey);
        if (!authenticated || !servicesAvailable || playId == null || score < 0L) {
            return false;
        }
        try {
            PlayGames.getLeaderboardsClient(activity).submitScore(playId, score);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "submitLeaderboardScore failed gracefully: " + t.getMessage());
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    public boolean showLeaderboardUI(String gameKey) {
        if (!authenticated || !servicesAvailable || !hasConfiguredLeaderboards()) {
            return false;
        }
        try {
            String playId = resolveLeaderboardId(gameKey);
            if (playId != null) {
                PlayGames.getLeaderboardsClient(activity)
                        .getLeaderboardIntent(playId)
                        .addOnSuccessListener(activity, intent -> launchIntentSafely(intent, RC_LEADERBOARD_UI))
                        .addOnFailureListener(activity, e ->
                                Log.w(TAG, "Could not open Play Games leaderboard UI: " + e.getMessage()));
            } else {
                PlayGames.getLeaderboardsClient(activity)
                        .getAllLeaderboardsIntent()
                        .addOnSuccessListener(activity, intent -> launchIntentSafely(intent, RC_LEADERBOARD_UI))
                        .addOnFailureListener(activity, e ->
                                Log.w(TAG, "Could not open Play Games leaderboards UI: " + e.getMessage()));
            }
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "showLeaderboardUI failed gracefully: " + t.getMessage());
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private void launchIntentSafely(Intent intent, int requestCode) {
        if (intent == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        try {
            activity.startActivityForResult(intent, requestCode);
        } catch (Throwable t) {
            Log.w(TAG, "Failed to launch Play Games UI intent: " + t.getMessage());
        }
    }

    private void emitAuthChanged() {
        if (eventDispatcher != null) {
            eventDispatcher.dispatch("auth_changed", getStatusJson());
        }
    }
}
