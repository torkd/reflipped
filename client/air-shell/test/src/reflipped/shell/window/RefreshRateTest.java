package reflipped.shell.window;

public final class RefreshRateTest {
    public static void main(String[] args) {
        check(1, 60.000004f, 120.00001f, 90f);  // a Poco F4
        check(0, 120f, 60f);
        check(0, 59.94f, 90f);                  // 90 Hz shows 60 fps unevenly
        check(1, 60f, 119.88f, 144f);
        check(1, 0f, 60f, 0f);                  // 0: a mode with another resolution
        check(-1, 90f);
        check(-1);
        System.out.println("The display runs at the highest multiple of 60 Hz it has, up to 120");
    }

    private static void check(int want, float... rates) {
        int got = RefreshRate.best(rates);
        if (got != want) throw new AssertionError(java.util.Arrays.toString(rates) + ": " + got + ", not " + want);
    }
}
