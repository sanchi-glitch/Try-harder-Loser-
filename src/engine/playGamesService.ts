/**
 * Google Play Games Services v2 WebView Bridge Client for Try Harder, Loser
 * (Android package: com.sanvex.game.tryharderloser · Project ID: 855671602559).
 *
 * Bridges cleanly to `window.AndroidPlayGames` exposed by `MainActivity.java`.
 * Gracefully degrades to no-op in web browsers or on devices without Google Play Services.
 * Achievements & leaderboards remain safely dormant until real Play Console IDs are added.
 */

export interface PlayGamesStatus {
  available: boolean;
  authenticated: boolean;
  authInProgress: boolean;
  playerId: string;
  displayName: string;
  status: string;
  achievementsConfigured: boolean;
  leaderboardsConfigured: boolean;
}

interface NativeAndroidPlayGamesBridge {
  isAvailable?: () => boolean;
  isAuthenticated?: () => boolean;
  getStatusJson?: () => string;
  authenticateSilently?: () => void;
  signIn?: () => void;
  unlockAchievement?: (gameKey: string) => boolean;
  incrementAchievement?: (gameKey: string, steps: number) => boolean;
  submitLeaderboardScore?: (gameKey: string, score: number) => boolean;
  showAchievements?: () => void;
  showLeaderboard?: (gameKey: string) => void;
}

declare global {
  interface Window {
    AndroidPlayGames?: NativeAndroidPlayGamesBridge;
    __onPlayGamesEvent?: (event: string, payload?: PlayGamesStatus) => void;
  }
}

const DEFAULT_STATUS: PlayGamesStatus = {
  available: false,
  authenticated: false,
  authInProgress: false,
  playerId: '',
  displayName: '',
  status: 'unavailable',
  achievementsConfigured: false,
  leaderboardsConfigured: false,
};

class PlayGamesService {
  private status: PlayGamesStatus = { ...DEFAULT_STATUS };
  private listeners = new Set<(status: PlayGamesStatus) => void>();

  constructor() {
    if (typeof window !== 'undefined') {
      window.__onPlayGamesEvent = (event, payload) => {
        if (event === 'auth_changed' && payload) {
          this.status = { ...DEFAULT_STATUS, ...payload };
          this.emit();
        }
      };
      this.syncFromNative();
    }
  }

  private getBridge(): NativeAndroidPlayGamesBridge | null {
    if (typeof window === 'undefined') return null;
    return window.AndroidPlayGames ?? null;
  }

  public hasNativeBridge(): boolean {
    return this.getBridge() !== null;
  }

  public syncFromNative(): PlayGamesStatus {
    const bridge = this.getBridge();
    if (!bridge?.getStatusJson) {
      return this.status;
    }
    try {
      const parsed = JSON.parse(bridge.getStatusJson()) as Partial<PlayGamesStatus>;
      this.status = { ...DEFAULT_STATUS, ...parsed };
      this.emit();
    } catch {
      // Keep current status gracefully on parse error
    }
    return this.status;
  }

  public getStatus(): PlayGamesStatus {
    return { ...this.status };
  }

  public subscribe(listener: (status: PlayGamesStatus) => void): () => void {
    this.listeners.add(listener);
    listener(this.getStatus());
    return () => {
      this.listeners.delete(listener);
    };
  }

  public authenticateSilently(): void {
    try {
      this.getBridge()?.authenticateSilently?.();
    } catch {
      // Graceful fallback
    }
  }

  public signIn(): void {
    try {
      this.getBridge()?.signIn?.();
    } catch {
      // Graceful fallback
    }
  }

  public unlockAchievement(gameKey: string): boolean {
    try {
      return Boolean(this.getBridge()?.unlockAchievement?.(gameKey));
    } catch {
      return false;
    }
  }

  public incrementAchievement(gameKey: string, steps: number): boolean {
    try {
      return Boolean(this.getBridge()?.incrementAchievement?.(gameKey, steps));
    } catch {
      return false;
    }
  }

  public submitLeaderboardScore(gameKey: string, score: number): boolean {
    try {
      return Boolean(this.getBridge()?.submitLeaderboardScore?.(gameKey, score));
    } catch {
      return false;
    }
  }

  public showAchievements(): void {
    try {
      this.getBridge()?.showAchievements?.();
    } catch {
      // Graceful fallback
    }
  }

  public showLeaderboard(gameKey = ''): void {
    try {
      this.getBridge()?.showLeaderboard?.(gameKey);
    } catch {
      // Graceful fallback
    }
  }

  private emit(): void {
    const snapshot = this.getStatus();
    for (const listener of this.listeners) {
      listener(snapshot);
    }
  }
}

export const playGamesService = new PlayGamesService();
