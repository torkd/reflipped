package reflipped.shell.window;

/** Which of the display's refresh rates suits the game. Plain arithmetic, tested without Android. */
final class RefreshRate {
    /** What the game asks AIR for; AIR never runs it faster, whatever the display does. */
    static final int GAME_FPS = 60;
    /** Beyond this the display only uses more power. */
    private static final int MAX = 120;

    private RefreshRate() {
    }

    /**
     * The index of the best of `rates`, or -1. A frame that isn't ready in time waits for the display's next refresh: at
     * 60 Hz a frame of 17 ms is shown for 33, so the game drops from 60 to 30 fps at once; at 120 Hz it is shown for 25.
     * Only multiples of the game's rate count: at 90 Hz its frames would take one and two refreshes in turn.
     */
    static int best(float[] rates) {
        int best = -1;
        for (int i = 0; i < rates.length; i++) {
            int rate = Math.round(rates[i]);  // displays report 60.000004 or 59.94
            if (rate <= 0 || rate > MAX || rate % GAME_FPS != 0) continue;
            if (best < 0 || rate > Math.round(rates[best])) best = i;
        }
        return best;
    }
}
