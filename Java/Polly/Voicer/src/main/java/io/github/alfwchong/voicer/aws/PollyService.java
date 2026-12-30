package io.github.alfwchong.voicer.aws;

import io.github.alfwchong.voicer.model.SpeechMark;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.polly.PollyClient;
import software.amazon.awssdk.services.polly.model.OutputFormat;
import software.amazon.awssdk.services.polly.model.SpeechMarkType;
import software.amazon.awssdk.services.polly.model.StartSpeechSynthesisTaskRequest;
import software.amazon.awssdk.services.polly.model.SynthesisTask;
import software.amazon.awssdk.services.polly.model.SynthesizeSpeechRequest;
import software.amazon.awssdk.services.polly.model.SynthesizeSpeechResponse;
import software.amazon.awssdk.services.polly.model.TextType;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.function.Consumer;

public class PollyService {
    private static final long TASK_TIMEOUT_MS = 30 * 60_000L;
    private final PollyClient polly;

    public PollyService(PollyClient polly) {
        this.polly = polly;
    }

    /** Up to 3,000 billable characters: synchronous call, MP3 written to a local file. */
    public void synthesizeToFile(String ssml, String engine, String voice, int sampleRate, Path out) {
        SynthesizeSpeechRequest req = SynthesizeSpeechRequest.builder()
                .text(ssml).textType(TextType.SSML).engine(engine).voiceId(voice)
                .outputFormat(OutputFormat.MP3).sampleRate(String.valueOf(sampleRate)).build();
        try (ResponseInputStream<SynthesizeSpeechResponse> in = polly.synthesizeSpeech(req)) {
            Files.createDirectories(out.getParent());
            Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Sentence timings. Returns an empty list if the engine or voice does not support speech marks. */
    public List<SpeechMark> sentenceMarks(String ssml, String engine, String voice) {
        try {
            SynthesizeSpeechRequest req = SynthesizeSpeechRequest.builder()
                    .text(ssml).textType(TextType.SSML).engine(engine).voiceId(voice)
                    .outputFormat(OutputFormat.JSON).speechMarkTypes(SpeechMarkType.SENTENCE).build();
            try (ResponseInputStream<SynthesizeSpeechResponse> in = polly.synthesizeSpeech(req)) {
                return SpeechMark.parseLines(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            return List.of();
        }
    }

    /** Up to 100,000 characters: asynchronous task that writes to S3. Returns the task id. */
    public String startTask(String ssml, String engine, String voice, int sampleRate,
                            String bucket, String keyPrefix, boolean speechMarks) {
        StartSpeechSynthesisTaskRequest.Builder b = StartSpeechSynthesisTaskRequest.builder()
                .text(ssml).textType(TextType.SSML).engine(engine).voiceId(voice)
                .outputS3BucketName(bucket).outputS3KeyPrefix(keyPrefix);
        if (speechMarks) {
            b.outputFormat(OutputFormat.JSON).speechMarkTypes(SpeechMarkType.SENTENCE);
        } else {
            b.outputFormat(OutputFormat.MP3).sampleRate(String.valueOf(sampleRate));
        }
        return polly.startSpeechSynthesisTask(b.build()).synthesisTask().taskId();
    }

    /** Polls until the task finishes and returns its output URI. */
    public String waitFor(String taskId, Consumer<String> progress) {
        long start = System.currentTimeMillis();
        while (true) {
            SynthesisTask t = polly.getSpeechSynthesisTask(r -> r.taskId(taskId)).synthesisTask();
            switch (t.taskStatus()) {
                case COMPLETED:
                    return t.outputUri();
                case FAILED:
                    throw new IllegalStateException("Polly task failed: " + t.taskStatusReason());
                default:
                    progress.accept("Long job " + t.taskStatusAsString().toLowerCase() + "… "
                            + (System.currentTimeMillis() - start) / 1000 + "s");
            }
            if (System.currentTimeMillis() - start > TASK_TIMEOUT_MS) {
                throw new IllegalStateException("Timed out waiting for Polly task " + taskId);
            }
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for Polly");
            }
        }
    }
}
