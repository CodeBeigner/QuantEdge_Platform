package com.QuantPlatformApplication.QuantPlatformApplication.service.delta;

import com.QuantPlatformApplication.QuantPlatformApplication.config.EncryptionConfig;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

/** These credentials belong only to the account viewer. Execution adapters cannot look them up. */
@Service
@ConditionalOnProperty(name = "quantedge.delta-account.enabled", havingValue = "true")
public class DeltaAccountService {
    public record Balance(String asset, String total, String available) {}
    public record Position(String product, String contracts, String entryPrice) {}
    public record Portfolio(Instant observedAt, List<Balance> balances, List<Position> positions) {}

    private final JdbcTemplate db;
    private final EncryptionConfig cipher;
    private final WebClient http;
    private final String environment;

    public DeltaAccountService(JdbcTemplate db, WebClient.Builder builder,
            @Value("${quantedge.delta-account.environment:testnet}") String environment,
            @Value("${quantedge.delta-account.encryption-key:}") String encryptionKey) {
        this.db = db;
        this.environment = environment;
        String host = switch (environment) {
            case "testnet" -> "https://cdn-ind.testnet.deltaex.org";
            case "production" -> "https://api.india.delta.exchange";
            default -> throw new IllegalArgumentException("Unknown Delta India account environment");
        };
        cipher = EncryptionConfig.fromBase64Key(encryptionKey);
        http = builder.clone().baseUrl(host).defaultHeader("User-Agent", "QuantEdge/1.0").build();
    }

    private long owner(String email) {
        return db.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    public Map<String, Object> status(String email) {
        Boolean linked = db.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM delta_account_links WHERE user_id = ? AND environment = ?)",
                Boolean.class, owner(email), environment);
        return Map.of("environment", environment, "linked", Boolean.TRUE.equals(linked));
    }

    public Portfolio link(String email, String key, String secret) {
        long id = owner(email);
        Portfolio verified = fetch(key, secret);
        db.update("""
                INSERT INTO delta_account_links (user_id, environment, encrypted_api_key, encrypted_api_secret)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, environment) DO UPDATE SET
                  encrypted_api_key = EXCLUDED.encrypted_api_key, encrypted_api_secret = EXCLUDED.encrypted_api_secret
                """, id, environment, cipher.encrypt(key, context(id, "key")), cipher.encrypt(secret, context(id, "secret")));
        return verified;
    }

    public Portfolio refresh(String email) {
        long id = owner(email);
        var saved = db.query("SELECT encrypted_api_key, encrypted_api_secret FROM delta_account_links WHERE user_id = ? AND environment = ?",
                (rs, row) -> new String[]{rs.getString(1), rs.getString(2)}, id, environment);
        if (saved.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No Delta account linked");
        String[] keys = saved.getFirst();
        return fetch(cipher.decrypt(keys[0], context(id, "key")), cipher.decrypt(keys[1], context(id, "secret")));
    }

    public void unlink(String email) {
        db.update("DELETE FROM delta_account_links WHERE user_id = ? AND environment = ?", owner(email), environment);
    }

    private String context(long id, String field) {
        return "delta-account/" + environment + "/" + id + "/" + field;
    }

    private Portfolio fetch(String key, String secret) {
        var balances = read("/v2/wallet/balances", key, secret).map(rows ->
                rows.stream().map(n -> new Balance(field(n, "asset_symbol"), field(n, "balance"), field(n, "available_balance"))).toList());
        var positions = read("/v2/positions/margined", key, secret).map(rows ->
                rows.stream().map(n -> new Position(field(n, "product_symbol"), field(n, "size"), field(n, "entry_price"))).toList());
        return Mono.zip(balances, positions, (b, p) -> new Portfolio(Instant.now(), b, p))
                .timeout(Duration.ofSeconds(12))
                .onErrorMap(e -> !(e instanceof ResponseStatusException), e -> unavailable())
                .block();
    }

    private static String field(JsonNode row, String name) {
        var value = row.path(name);
        return value.isTextual() || value.isNumber() ? value.asText() : null;
    }

    private Mono<List<JsonNode>> read(String path, String key, String secret) {
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String signature = DeltaExchangeClient.generateSignature("GET", timestamp, path, "", "", secret);
        return http.get().uri(path).header("api-key", key).header("timestamp", timestamp).header("signature", signature)
                .retrieve()
                .onStatus(s -> s.value() == 401 || s.value() == 403, r -> Mono.just(new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "Delta denied the account read. Check the environment, Read Data permission and IP allowlist.")))
                .bodyToMono(JsonNode.class)
                .switchIfEmpty(Mono.error(unavailable()))
                .map(body -> {
                    JsonNode result = body.path("result");
                    if (!body.path("success").asBoolean(false) || !result.isArray()) throw unavailable();
                    return StreamSupport.stream(result.spliterator(), false).toList();
                });
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not verify a complete portfolio from Delta");
    }
}
