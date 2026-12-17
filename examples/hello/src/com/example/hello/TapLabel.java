package com.example.hello;

/** Plain Java in a Kotlin app: Kodok compiles it with javac, and Kotlin calls it like any other code. */
public final class TapLabel {
    private TapLabel() {}

    public static String of(int taps) {
        if (taps == 0) return "Tap me";
        return taps == 1 ? "Tapped once" : "Tapped " + taps + " times";
    }
}
