package ca.docgix.core.scan;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

import java.nio.file.Path;

@Configuration
public class StorageConfig {

    @Bean
    public ScanStorage scanStorage(StorageProperties properties) {
        if (properties.bucket().isBlank()) {
            return new LocalScanStorage(Path.of(properties.directory()));
        }
        return new S3ScanStorage(S3Client.builder().region(Region.of(properties.region())).build(),
                properties.bucket());
    }
}
