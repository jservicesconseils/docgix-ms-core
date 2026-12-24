package ca.docgix.core.caller;

import ca.docgix.core.common.ApiException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Demande à docgix-ms-identity qui se cache derrière un jeton. Le jeton seul ne
 * suffit pas : il reste valable jusqu'à une heure après une désactivation.
 */
@Component
public class IdentityClient {

    /** Le délai maximal avant qu'une désactivation ou un changement de groupe prenne effet ici. */
    private static final Duration FRESHNESS = Duration.ofSeconds(30);

    /** Une autre organisation, vue du guichet (OrganizationSearchController, docgix-ms-identity). */
    public record OrganizationMatch(UUID id, String name, String city, String countryCode, boolean verified) {
    }

    public record PersonMatch(UUID id, String fullName, String jobTitle) {
    }

    private record ErrorBody(String code, String message) {
    }

    private final RestClient http;
    private final Cache<String, IdentityAccount> accounts =
            Caffeine.newBuilder().expireAfterWrite(FRESHNESS).maximumSize(10_000).build();

    public IdentityClient(@Value("${docgix.identity.url}") String url) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        requests.setReadTimeout(Duration.ofSeconds(5));
        this.http = RestClient.builder().baseUrl(url).requestFactory(requests).build();
    }

    public IdentityAccount account(String token) {
        return accounts.get(token, this::fetch);
    }

    /** Tous les comptes de l'organisation. Pas de copie gardée : un collègue invité à l'instant doit y être. */
    public List<Colleague> directory(String token) {
        return get("/directory", token, new ParameterizedTypeReference<>() {
        });
    }

    public List<OrganizationMatch> searchOrganizations(String token, String query) {
        return get("/organizations?query={query}", token, new ParameterizedTypeReference<>() {
        }, query);
    }

    public OrganizationMatch organization(String token, UUID id) {
        return get("/organizations/{id}", token, ParameterizedTypeReference.forType(OrganizationMatch.class), id);
    }

    public List<PersonMatch> searchPeople(String token, UUID organizationId, String query) {
        return get("/organizations/{id}/people?query={query}", token, new ParameterizedTypeReference<>() {
        }, organizationId, query);
    }

    public PersonMatch person(String token, UUID organizationId, UUID accountId) {
        return get("/organizations/{id}/people/{accountId}", token,
                ParameterizedTypeReference.forType(PersonMatch.class), organizationId, accountId);
    }

    private IdentityAccount fetch(String token) {
        return get("/me", token, ParameterizedTypeReference.forType(IdentityAccount.class));
    }

    private <T> T get(String path, String token, ParameterizedTypeReference<T> type, Object... values) {
        try {
            return http.get().uri(path, values).headers(headers -> headers.setBearerAuth(token)).retrieve().body(type);
        } catch (RestClientResponseException e) {
            throw refused(e);
        } catch (RestClientException e) {
            throw ApiException.identityUnavailable();
        }
    }

    /** Un refus (compte désactivé, invitation en attente…) est transmis tel quel ; le reste est une panne. */
    private static ApiException refused(RestClientResponseException e) {
        HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
        if (status == HttpStatus.UNAUTHORIZED) {
            return new ApiException(status, "UNAUTHORIZED", "Jeton refusé");
        }
        if (status == HttpStatus.FORBIDDEN || status == HttpStatus.NOT_FOUND) {
            ErrorBody body = body(e);
            if (body != null && body.code() != null) {
                return new ApiException(HttpStatus.FORBIDDEN, body.code(), body.message());
            }
        }
        return ApiException.identityUnavailable();
    }

    private static ErrorBody body(RestClientResponseException e) {
        try {
            return e.getResponseBodyAs(ErrorBody.class);
        } catch (RestClientException | IllegalStateException unreadable) {
            return null;
        }
    }
}
