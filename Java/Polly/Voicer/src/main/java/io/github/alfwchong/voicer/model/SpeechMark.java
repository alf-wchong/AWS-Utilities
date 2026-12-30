package io.github.alfwchong.voicer.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.github.alfwchong.voicer.util.Json;

import java.util.ArrayList;
import java.util.List;

/** One line of Polly speech-mark output. time is in milliseconds. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SpeechMark(long time, String type, long start, long end, String value) {

    public static List<SpeechMark> parseLines(String text) {
        List<SpeechMark> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\\R")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            try {
                out.add(Json.MAPPER.readValue(line, SpeechMark.class));
            } catch (Exception ignore) {
                // skip malformed line
            }
        }
        return out;
    }
}
