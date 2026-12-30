package io.github.alfwchong.voicer.util;

import io.github.alfwchong.voicer.config.Config;

import java.io.IOException;
import java.nio.file.Files;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** Writes to ~/.voicer/voicer.log (rotates, 1 MB x 3 files) and to the console. */
public final class Log {
    private static final Logger L = Logger.getLogger("voicer");

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "%1$tF %1$tT %4$-7s %5$s%6$s%n");
        try {
            Files.createDirectories(Config.DIR);
            FileHandler fh = new FileHandler(Config.DIR.resolve("voicer%g.log").toString(), 1_000_000, 3, true);
            fh.setFormatter(new SimpleFormatter());
            L.addHandler(fh);
        } catch (IOException e) {
            System.err.println("Voicer: cannot open log file: " + e.getMessage());
        }
        L.setLevel(Level.ALL);
    }

    private Log() { }

    public static void info(String m) { L.info(m); }
    public static void warn(String m) { L.warning(m); }
    public static void error(String m, Throwable t) { L.log(Level.SEVERE, m, t); }
}
