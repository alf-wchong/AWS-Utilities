package io.github.alfwchong.voicer.util;

import io.github.alfwchong.voicer.config.Config;

public final class Pricing {
    private Pricing() { }

    /** Estimated USD cost. Prices per 1M characters are editable in Settings. */
    public static double estimate(Config c, String engine, int chars) {
        return chars * c.getPrice(engine) / 1_000_000.0;
    }
}
