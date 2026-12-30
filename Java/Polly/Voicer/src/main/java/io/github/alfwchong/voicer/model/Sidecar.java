package io.github.alfwchong.voicer.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/** Stored next to each MP3 in S3 as <name>.json: the SSML used plus sentence timings. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Sidecar(String ssml, String engine, String voiceId, String languageCode,
                      String page, String section, String created, List<SpeechMark> marks) {

    public Sidecar withMarks(List<SpeechMark> m) {
        return new Sidecar(ssml, engine, voiceId, languageCode, page, section, created, m);
    }

    public List<SpeechMark> sentenceMarks() {
        return marks == null ? List.of()
                : marks.stream().filter(x -> "sentence".equals(x.type())).toList();
    }
}
