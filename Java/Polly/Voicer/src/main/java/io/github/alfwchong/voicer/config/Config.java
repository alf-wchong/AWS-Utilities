package io.github.alfwchong.voicer.config;

import software.amazon.awssdk.profiles.ProfileFile;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Properties;

/** Settings stored in ~/.voicer/config.properties. */
public class Config {
    public static final Path DIR = Paths.get(System.getProperty("user.home"), ".voicer");
    public static final Path FILE = DIR.resolve("config.properties");

    private static final Map<String, Double> DEFAULT_PRICES = Map.of(
            "standard", 4.0, "neural", 16.0, "long-form", 100.0, "generative", 30.0);

    private final Properties p = new Properties();

    public static Config load() {
        Config c = new Config();
        try {
            Files.createDirectories(DIR);
            if (Files.exists(FILE)) {
                try (Reader r = Files.newBufferedReader(FILE)) {
                    c.p.load(r);
                }
            }
        } catch (IOException e) {
            System.err.println("Voicer: could not read " + FILE + ": " + e.getMessage());
        }
        return c;
    }

    public void save() throws IOException {
        Files.createDirectories(DIR);
        try (Writer w = Files.newBufferedWriter(FILE)) {
            p.store(w, "Voicer settings");
        }
    }

    private String get(String k, String def) {
        String v = p.getProperty(k);
        return v == null || v.isBlank() ? def : v.trim();
    }

    private void put(String k, String v) {
        if (v == null || v.isBlank()) p.remove(k); else p.setProperty(k, v.trim());
    }

    private int getInt(String k, int def) {
        try { return Integer.parseInt(get(k, String.valueOf(def))); } catch (NumberFormatException e) { return def; }
    }

    // ---- AWS ----
    public String getProfile() { return get("aws.profile", "default"); }
    public void setProfile(String v) { put("aws.profile", v); }

    /** Region typed in Settings; empty means "use the profile's region". */
    public String getRegionOverride() { return get("aws.region", ""); }
    public void setRegionOverride(String v) { put("aws.region", v); }

    /** Effective region: override, else the profile's region, else AWS_REGION, else us-east-1. */
    public String getRegion() {
        String o = getRegionOverride();
        if (!o.isBlank()) return o;
        String r = profileRegion(getProfile());
        if (r != null) return r;
        String env = System.getenv("AWS_REGION");
        if (env != null && !env.isBlank()) return env;
        return "us-east-1";
    }

    /** Region for Polly: polly.region, else the general region. */
    public String getPollyRegionOverride() { return get("polly.region", ""); }
    public void setPollyRegionOverride(String v) { put("polly.region", v); }
    public String getPollyRegion() {
        String o = getPollyRegionOverride();
        return o.isBlank() ? getRegion() : o;
    }

    /** Region for S3: s3.region, else the general region. */
    public String getS3RegionOverride() { return get("s3.region", ""); }
    public void setS3RegionOverride(String v) { put("s3.region", v); }
    public String getS3Region() {
        String o = getS3RegionOverride();
        return o.isBlank() ? getRegion() : o;
    }

    public static String profileRegion(String profile) {
        try {
            return ProfileFile.defaultProfileFile().profile(profile)
                    .flatMap(x -> x.property("region")).orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    // ---- S3 ----
    public String getBucket() { return get("s3.bucket", ""); }
    public void setBucket(String v) { put("s3.bucket", v); }
    public String getPrefix() { return get("s3.prefix", "voicer/"); }
    public void setPrefix(String v) { put("s3.prefix", v); }
    /** ASK, TIMESTAMP or OVERWRITE. */
    public String getCollision() { return get("s3.onExisting", "ASK"); }
    public void setCollision(String v) { put("s3.onExisting", v); }

    // ---- Voice defaults ----
    public String getEngine() { return get("default.engine", "neural"); }
    public void setEngine(String v) { put("default.engine", v); }
    public String getLanguage() { return get("default.language", "en-US"); }
    public void setLanguage(String v) { put("default.language", v); }
    public String getVoice() { return get("default.voice", "Joanna"); }
    public void setVoice(String v) { put("default.voice", v); }

    // ---- Audio ----
    public int getSampleRate() { return getInt("audio.sampleRate", 24000); }
    public void setSampleRate(int v) { put("audio.sampleRate", String.valueOf(v)); }

    // ---- Cache ----
    public Path getCacheDir() {
        String v = get("cache.dir", "");
        return v.isBlank() ? DIR.resolve("cache") : Paths.get(v);
    }
    public void setCacheDir(String v) { put("cache.dir", v); }
    public int getCacheMaxMb() { return getInt("cache.maxMb", 500); }
    public void setCacheMaxMb(int v) { put("cache.maxMb", String.valueOf(v)); }

    // ---- Pricing (USD per 1M characters) ----
    public double getPrice(String engine) {
        double def = DEFAULT_PRICES.getOrDefault(engine, 16.0);
        try { return Double.parseDouble(get("price." + engine, String.valueOf(def))); }
        catch (NumberFormatException e) { return def; }
    }
    public void setPrice(String engine, double v) { put("price." + engine, String.valueOf(v)); }
}

