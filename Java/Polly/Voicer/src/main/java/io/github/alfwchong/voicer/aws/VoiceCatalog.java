package io.github.alfwchong.voicer.aws;

import com.fasterxml.jackson.core.type.TypeReference;
import io.github.alfwchong.voicer.config.Config;
import io.github.alfwchong.voicer.model.VoiceInfo;
import io.github.alfwchong.voicer.util.Json;
import io.github.alfwchong.voicer.util.Log;
import software.amazon.awssdk.services.polly.PollyClient;
import software.amazon.awssdk.services.polly.model.DescribeVoicesResponse;
import software.amazon.awssdk.services.polly.model.Voice;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Voice list pulled from Polly once at startup (or on File > Refresh voices).
 * Engines, languages and voices are all derived from it. A copy is saved to
 * ~/.voicer/voices.json and used when Polly cannot be reached.
 */
public class VoiceCatalog {
    public static final List<String> ENGINE_ORDER = List.of("standard", "neural", "long-form", "generative");
    private static final Path CACHE = Config.DIR.resolve("voices.json");

    public record Language(String code, String name) {
        @Override public String toString() { return name + " (" + code + ")"; }
    }

    private volatile List<VoiceInfo> voices = List.of();

    public static String engineLabel(String e) {
        return switch (e) {
            case "standard" -> "Standard";
            case "neural" -> "Neural";
            case "long-form" -> "Long-form";
            case "generative" -> "Generative";
            default -> e;
        };
    }

    /** One DescribeVoices call (paged); each voice lists every engine it supports. */
    public void loadFromPolly(PollyClient polly) {
        List<VoiceInfo> out = new ArrayList<>();
        String token = null;
        do {
            final String t = token;
            DescribeVoicesResponse r = polly.describeVoices(b -> b.nextToken(t));
            for (Voice v : r.voices()) {
                out.add(new VoiceInfo(v.idAsString(), v.name(), v.genderAsString(),
                        v.languageCodeAsString(), v.languageName(), v.supportedEnginesAsStrings()));
            }
            token = r.nextToken();
        } while (token != null && !token.isEmpty());
        if (out.isEmpty()) throw new IllegalStateException("Polly returned no voices");
        for (String e : ENGINE_ORDER) {
            long n = out.stream().filter(x -> x.engines() != null && x.engines().contains(e)).count();
            Log.info("DescribeVoices engine=" + e + ": " + n + " voices");
        }
        Log.info("Voice catalog: " + out.size() + " voices, engines " + enginesOf(out));
        voices = List.copyOf(out);
        try {
            Files.createDirectories(Config.DIR);
            Json.MAPPER.writeValue(CACHE.toFile(), out);
        } catch (IOException ignore) { }
    }

    private static Set<String> enginesOf(List<VoiceInfo> vs) {
        Set<String> s = new LinkedHashSet<>();
        vs.forEach(x -> { if (x.engines() != null) s.addAll(x.engines()); });
        return s;
    }

    public boolean loadFromCache() {
        try {
            if (!Files.exists(CACHE)) return false;
            voices = Json.MAPPER.readValue(CACHE.toFile(), new TypeReference<List<VoiceInfo>>() { });
            Log.warn("Using cached voice list " + CACHE + ": " + voices.size() + " voices, engines " + enginesOf(voices));
            return !voices.isEmpty();
        } catch (IOException e) {
            return false;
        }
    }

    public int size() { return voices.size(); }

    public List<String> engines() {
        Set<String> present = new HashSet<>();
        voices.forEach(v -> { if (v.engines() != null) present.addAll(v.engines()); });
        List<String> out = new ArrayList<>();
        for (String e : ENGINE_ORDER) if (present.contains(e)) out.add(e);
        for (String e : present) if (!out.contains(e)) out.add(e);
        return out;
    }

    public List<Language> languages(String engine) {
        Map<String, Language> m = new LinkedHashMap<>();
        for (VoiceInfo v : voices) {
            if (v.engines() != null && v.engines().contains(engine)) {
                m.putIfAbsent(v.languageCode(), new Language(v.languageCode(), v.languageName()));
            }
        }
        return m.values().stream().sorted(Comparator.comparing(Language::name)).toList();
    }

    public List<VoiceInfo> voices(String engine, String languageCode) {
        return voices.stream()
                .filter(v -> v.engines() != null && v.engines().contains(engine)
                        && languageCode.equals(v.languageCode()))
                .sorted(Comparator.comparing(VoiceInfo::name)).toList();
    }
}

