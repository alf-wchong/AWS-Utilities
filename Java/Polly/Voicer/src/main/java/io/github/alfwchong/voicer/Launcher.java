package io.github.alfwchong.voicer;

/**
 * Entry point for the shaded jar. A main class that does not extend
 * javafx.application.Application lets JavaFX start from the classpath.
 */
public final class Launcher {
    private Launcher() { }

    public static void main(String[] args) {
        VoicerApp.main(args);
    }
}
