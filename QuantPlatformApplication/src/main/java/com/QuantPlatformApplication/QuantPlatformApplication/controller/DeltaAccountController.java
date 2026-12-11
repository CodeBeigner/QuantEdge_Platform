package com.QuantPlatformApplication.QuantPlatformApplication.controller;

import com.QuantPlatformApplication.QuantPlatformApplication.service.delta.DeltaAccountService;
import com.QuantPlatformApplication.QuantPlatformApplication.service.delta.DeltaAccountService.Portfolio;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/account-links/delta")
public class DeltaAccountController {
    private final Optional<DeltaAccountService> service;

    public DeltaAccountController(Optional<DeltaAccountService> service) {
        this.service = service;
    }

    public record Credentials(String apiKey, String apiSecret) {
        @Override public String toString() { return "Delta credentials [redacted]"; }
    }

    @GetMapping
    public Map<String, Object> status(Principal user) {
        return service.map(s -> s.status(user.getName())).orElse(Map.of("environment", "disabled", "linked", false));
    }

    @PutMapping
    public Portfolio link(Principal user, @RequestBody Credentials credentials) {
        var account = enabled();
        if (!valid(credentials.apiKey()) || !valid(credentials.apiSecret())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the key and secret for this environment");
        }
        return account.link(user.getName(), credentials.apiKey(), credentials.apiSecret());
    }

    private boolean valid(String value) {
        return value != null && value.matches("[!-~]{1,256}");
    }

    @GetMapping("/portfolio")
    public Portfolio refresh(Principal user) {
        return enabled().refresh(user.getName());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlink(Principal user) {
        enabled().unlink(user.getName());
    }

    private DeltaAccountService enabled() {
        return service.orElseThrow(() -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Account linking is disabled"));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> report(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("error", ex.getReason()));
    }
}
