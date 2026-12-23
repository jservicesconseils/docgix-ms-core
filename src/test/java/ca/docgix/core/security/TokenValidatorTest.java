package ca.docgix.core.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class TokenValidatorTest {

    private static final CognitoProperties COGNITO = new CognitoProperties("ca-central-1", "pool", "client", "");
    private static final String ISSUER = "https://cognito-idp.ca-central-1.amazonaws.com/pool";

    @Test
    void acceptsAnAccessTokenOfOurApplication() {
        assertThat(isAccepted(ISSUER, "access", "client")).isTrue();
    }

    @Test
    void rejectsAnotherPoolAnotherApplicationOrAnIdToken() {
        assertThat(isAccepted(ISSUER + "2", "access", "client")).isFalse();
        assertThat(isAccepted(ISSUER, "access", "autre")).isFalse();
        assertThat(isAccepted(ISSUER, "id", "client")).isFalse();
    }

    private static boolean isAccepted(String issuer, String tokenUse, String clientId) {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "RS256").subject("s").issuer(issuer)
                .claim("token_use", tokenUse).claim("client_id", clientId)
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        return !SecurityConfig.tokenValidator(COGNITO).validate(jwt).hasErrors();
    }
}
