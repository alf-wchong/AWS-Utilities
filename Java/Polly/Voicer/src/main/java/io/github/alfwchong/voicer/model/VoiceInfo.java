package io.github.alfwchong.voicer.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record VoiceInfo(String id, String name, String gender, String languageCode,
                        String languageName, List<String> engines) {
    @Override
    public String toString() {
        return name + (gender == null ? "" : " (" + gender + ")");
    }
}
