package io.github.alfwchong.voicer.aws;

import io.github.alfwchong.voicer.config.Config;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.polly.PollyClient;
import software.amazon.awssdk.services.s3.S3Client;

/** Builds Polly and S3 clients from the configured profile and region. */
public class AwsClients implements AutoCloseable {
    private final Config config;
    private PollyClient polly;
    private S3Client s3;

    public AwsClients(Config config) {
        this.config = config;
    }

    private AwsCredentialsProvider credentials() {
        String p = config.getProfile();
        return p.isBlank() ? DefaultCredentialsProvider.create() : ProfileCredentialsProvider.create(p);
    }

    public synchronized PollyClient polly() {
        if (polly == null) {
            polly = PollyClient.builder()
                    .region(Region.of(config.getPollyRegion()))
                    .credentialsProvider(credentials())
                    .build();
        }
        return polly;
    }

    public synchronized S3Client s3() {
        if (s3 == null) {
            s3 = S3Client.builder()
                    .region(Region.of(config.getS3Region()))
                    .crossRegionAccessEnabled(true)
                    .credentialsProvider(credentials())
                    .build();
        }
        return s3;
    }

    public S3Store s3Store() {
        return new S3Store(s3(), config.getBucket(), config.getPrefix());
    }

    @Override
    public synchronized void close() {
        if (polly != null) polly.close();
        if (s3 != null) s3.close();
        polly = null;
        s3 = null;
    }
}

