package com.QuantPlatformApplication.QuantPlatformApplication.service.delta;

import com.QuantPlatformApplication.QuantPlatformApplication.security.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.reactive.function.client.WebClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.reactive.function.client.ClientResponse;
import reactor.core.publisher.Mono;

import java.util.Base64;
import java.security.SecureRandom;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "quantedge.delta-account.enabled=true")
@AutoConfigureMockMvc
@Import(DeltaAccountIntegrationTest.Exchange.class)
@Transactional
class DeltaAccountIntegrationTest {
    static final String URL = "/api/v1/account-links/delta";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired JwtTokenProvider tokens;

    @DynamicPropertySource
    static void key(DynamicPropertyRegistry registry) {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        registry.add("quantedge.delta-account.encryption-key", () -> Base64.getEncoder().encodeToString(bytes));
    }

    @TestConfiguration
    static class Exchange {
        @Bean WebClientCustomizer simulatedExchange() {
            return builder -> builder.exchangeFunction(req -> {
                assertThat(req.url().getHost()).isEqualTo("cdn-ind.testnet.deltaex.org");
                assertThat(req.method().name()).isEqualTo("GET");
                assertThat(req.headers().getFirst("User-Agent")).isEqualTo("QuantEdge/1.0");
                String key = req.headers().getFirst("api-key");
                String path = req.url().getPath();
                assertThat(req.headers().getFirst("signature")).isEqualTo(DeltaExchangeClient.generateSignature(
                        "GET", req.headers().getFirst("timestamp"), path, "", "", "fixture-secret"));
                String rows = switch (path) {
                    case "/v2/wallet/balances" -> "[{\"asset_symbol\":\"INR\",\"balance\":\"15.20\",\"available_balance\":\"12.10\"}]";
                    case "/v2/positions/margined" -> "[]";
                    default -> throw new AssertionError("Unexpected exchange request");
                };
                if ("rejected".equals(key) && path.endsWith("/margined")) {
                    return Mono.just(ClientResponse.create(HttpStatus.FORBIDDEN).build());
                }
                return Mono.just(ClientResponse.create(HttpStatus.OK).header("Content-Type","application/json")
                        .body("{\"success\":true,\"result\":" + rows + "}").build());
            });
        }
    }

    private String user(String name) {
        String email = name + "@example.invalid";
        db.update("INSERT INTO users(name,email,password_hash) VALUES (?,?,?)", name, email, "!");
        return "Bearer " + tokens.generateToken(email);
    }

    @Test void privateAccountsRequireSignIn() throws Exception {
        mvc.perform(get(URL)).andExpect(status().is4xxClientError());
        mvc.perform(get(URL + "/portfolio")).andExpect(status().is4xxClientError());
    }

    @Test void readsVerifiedSnapshotsAndKeepsLinksPrivate() throws Exception {
        String alice = user("delta-a"), bob = user("delta-b");
        String payload = "{\"apiKey\":\"fixture-key\",\"apiSecret\":\"fixture-secret\"}";
        mvc.perform(put(URL).header("Authorization",alice).contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balances[0].total").value("15.20"))
                .andExpect(jsonPath("$.positions").isEmpty());
        assertThat(db.queryForObject("SELECT encrypted_api_key FROM delta_account_links WHERE user_id = (SELECT id FROM users WHERE email = 'delta-a@example.invalid')", String.class))
                .doesNotContain("fixture-key");
        mvc.perform(get(URL).header("Authorization",bob)).andExpect(jsonPath("$.linked").value(false));
        mvc.perform(get(URL + "/portfolio").header("Authorization",bob)).andExpect(status().isNotFound());
        mvc.perform(delete(URL).header("Authorization",bob)).andExpect(status().isNoContent());
        mvc.perform(put(URL).header("Authorization",alice).contentType(MediaType.APPLICATION_JSON)
                .content(payload.replace("fixture-key","rejected"))).andExpect(status().isUnprocessableEntity());
        mvc.perform(get(URL + "/portfolio").header("Authorization",alice)).andExpect(status().isOk())
                .andExpect(jsonPath("$.balances[0].available").value("12.10"));
        mvc.perform(delete(URL).header("Authorization",alice)).andExpect(status().isNoContent());
        mvc.perform(get(URL).header("Authorization",alice)).andExpect(jsonPath("$.linked").value(false));
    }
}
