package io.github.alfwchong.voicer.util;

import io.github.alfwchong.voicer.config.Config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Local copies of S3 audio so replays do not download again. Oldest files are evicted first. */
public class Cache {
    private final Path dir;
    private final long maxBytes;

    public Cache(Config c) {
        this.dir = c.getCacheDir();
        this.maxBytes = c.getCacheMaxMb() * 1024L * 1024L;
        try { Files.createDirectories(dir); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public Path pathFor(String s3Key) {
        return dir.resolve(s3Key.replace('/', '~'));
    }

    public void touch(Path p) {
        try { Files.setLastModifiedTime(p, FileTime.fromMillis(System.currentTimeMillis())); }
        catch (IOException ignore) { }
    }

    public void trim() {
        try (Stream<Path> s = Files.list(dir)) {
            List<Path> files = s.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(Cache::mtime)).toList();
            long total = files.stream().mapToLong(Cache::size).sum();
            for (Path p : files) {
                if (total <= maxBytes) break;
                total -= size(p);
                try { Files.deleteIfExists(p); } catch (IOException ignore) { }
            }
        } catch (IOException ignore) { }
    }

    private static FileTime mtime(Path p) {
        try { return Files.getLastModifiedTime(p); } catch (IOException e) { return FileTime.fromMillis(0); }
    }

    private static long size(Path p) {
        try { return Files.size(p); } catch (IOException e) { return 0; }
    }
}
