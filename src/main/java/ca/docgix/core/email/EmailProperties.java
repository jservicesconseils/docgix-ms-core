package ca.docgix.core.email;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code from} vide = aucun envoi : le courriel est écrit dans la console. */
@ConfigurationProperties("docgix.email")
public record EmailProperties(String from, String region) {
}
