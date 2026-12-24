package ca.docgix.core.caller;

import ca.docgix.core.common.ApiException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class IdentityClientTest {

    private HttpServer server;
    private IdentityClient client;
    private int status = 200;
    private String body;
    private final List<String> authorizations = new ArrayList<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/api/v1/me", exchange -> {
            authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        client = new IdentityClient("http://localhost:" + server.getAddress().getPort() + "/api/v1");
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void readsTheAccount_andAsksOnlyOnceForTheSameToken() {
        body = """
                {"id":"6f1c1c0e-0000-4000-8000-000000000001","type":"ORGANIZATION","role":"MEMBER",
                 "permissions":["registry.read","groups.read"],
                 "fullName":"Ama","mfaEnabled":false,"mfaRequired":false,"organization":{
                 "id":"6f1c1c0e-0000-4000-8000-000000000002","name":"Mairie","countryCode":"TG","language":"fr","timeZone":"Africa/Lome",
                 "city":"Novikopé"}}""";

        assertThat(client.account("jeton").organization().timeZone()).isEqualTo("Africa/Lome");
        assertThat(client.account("jeton").permissions()).contains("registry.read");
        client.account("jeton");

        assertThat(authorizations).containsExactly("Bearer jeton");
    }

    @Test
    void passesARefusalOn_andDoesNotRememberIt() {
        status = 403;
        body = """
                {"code":"ACCOUNT_DISABLED","message":"Ce compte est désactivé"}""";

        assertThat(errorCode()).isEqualTo("ACCOUNT_DISABLED");
        errorCode();
        assertThat(authorizations).hasSize(2);
    }

    @Test
    void searchQuery_isEncoded() {
        List<String> queries = new ArrayList<>();
        server.createContext("/api/v1/organizations", exchange -> {
            queries.add(exchange.getRequestURI().toString());
            byte[] bytes = "[]".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        client.searchOrganizations("jeton", "a&b=é {x}");
        assertThat(queries).containsExactly("/api/v1/organizations?query=a%26b%3D%C3%A9%20%7Bx%7D");
    }

    @Test
    void anythingElse_isAnOutage() {
        status = 500;
        body = "<html>panne</html>";
        assertThat(errorCode()).isEqualTo("IDENTITY_UNAVAILABLE");
        status = 404;
        assertThat(errorCode()).isEqualTo("IDENTITY_UNAVAILABLE");
        server.stop(0);
        assertThat(errorCode()).isEqualTo("IDENTITY_UNAVAILABLE");
    }

    private String errorCode() {
        return catchThrowableOfType(ApiException.class, () -> client.account("jeton")).getCode();
    }
}
