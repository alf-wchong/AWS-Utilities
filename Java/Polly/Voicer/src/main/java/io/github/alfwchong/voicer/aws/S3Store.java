package io.github.alfwchong.voicer.aws;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class S3Store {
    /** A saved MP3. name is the file name without ".mp3" (Page+Section). */
    public record Entry(String key, String name, long size, Instant modified) {
        @Override public String toString() { return name; }
    }

    private final S3Client s3;
    private final String bucket;
    private final String prefix;

    public S3Store(S3Client s3, String bucket, String prefix) {
        this.s3 = s3;
        this.bucket = bucket;
        this.prefix = normalize(prefix);
    }

    static String normalize(String p) {
        if (p == null) return "";
        p = p.trim().replaceAll("^/+", "");
        if (!p.isEmpty() && !p.endsWith("/")) p += "/";
        return p;
    }

    public String bucket() { return bucket; }
    public String mp3Key(String base) { return prefix + base + ".mp3"; }
    public String sidecarKey(String base) { return prefix + base + ".json"; }
    public static String sidecarKeyFor(String mp3Key) { return mp3Key.replaceAll("\\.mp3$", "") + ".json"; }
    public String tmpPrefix() { return prefix + ".voicer-tmp/"; }
    public String uri(String key) { return "s3://" + bucket + "/" + key; }

    public boolean exists(String key) {
        try {
            s3.headObject(b -> b.bucket(bucket).key(key));
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) return false;
            throw e;
        }
    }

    public void upload(String key, Path file, String contentType) {
        s3.putObject(b -> b.bucket(bucket).key(key).contentType(contentType), RequestBody.fromFile(file));
    }

    public void putJson(String key, String json) {
        s3.putObject(b -> b.bucket(bucket).key(key).contentType("application/json"),
                RequestBody.fromString(json, StandardCharsets.UTF_8));
    }

    public String getString(String key) {
        return s3.getObjectAsBytes(b -> b.bucket(bucket).key(key)).asUtf8String();
    }

    public void download(String key, Path dest) {
        try {
            Files.createDirectories(dest.getParent());
            Path tmp = dest.resolveSibling(dest.getFileName() + ".part");
            Files.deleteIfExists(tmp);
            s3.getObject(b -> b.bucket(bucket).key(key), ResponseTransformer.toFile(tmp));
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void move(String from, String to) {
        s3.copyObject(b -> b.sourceBucket(bucket).sourceKey(from).destinationBucket(bucket).destinationKey(to));
        delete(from);
    }

    public void delete(String key) {
        s3.deleteObject(b -> b.bucket(bucket).key(key));
    }

    /** MP3s directly under the prefix, newest first. */
    public List<Entry> listMp3() {
        List<Entry> out = new ArrayList<>();
        String tmp = tmpPrefix();
        s3.listObjectsV2Paginator(b -> b.bucket(bucket).prefix(prefix)).contents().forEach(o -> {
            String k = o.key();
            if (!k.endsWith(".mp3") || k.startsWith(tmp)) return;
            String rel = k.substring(prefix.length());
            if (rel.contains("/")) return;
            out.add(new Entry(k, rel.substring(0, rel.length() - 4), o.size(), o.lastModified()));
        });
        out.sort(Comparator.comparing(Entry::modified).reversed());
        return out;
    }

    /** Polly task output URIs are https URLs; turn one back into a key in this bucket. */
    public String keyFromUri(String uri) {
        URI u = URI.create(uri);
        String path = u.getPath();
        String host = u.getHost() == null ? "" : u.getHost();
        if (host.startsWith(bucket + ".")) return path.substring(1);
        return path.substring(bucket.length() + 2);
    }
}
