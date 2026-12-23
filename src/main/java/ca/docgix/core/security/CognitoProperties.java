package ca.docgix.core.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code endpoint} n'est rempli qu'en local, pour viser le Cognito simulé. */
@ConfigurationProperties("docgix.cognito")
public record CognitoProperties(String region, String userPoolId, String clientId, String endpoint) {

    public boolean isLocal() {
        return endpoint != null && !endpoint.isBlank();
    }

    public String issuer() {
        String base = isLocal() ? endpoint : "https://cognito-idp.%s.amazonaws.com".formatted(region);
        return base + "/" + userPoolId;
    }
}
