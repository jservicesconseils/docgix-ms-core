package ca.docgix.core.scan;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code bucket} vide = dossier local {@code directory}. */
@ConfigurationProperties("docgix.storage")
public record StorageProperties(String directory, String bucket, String region) {
}
