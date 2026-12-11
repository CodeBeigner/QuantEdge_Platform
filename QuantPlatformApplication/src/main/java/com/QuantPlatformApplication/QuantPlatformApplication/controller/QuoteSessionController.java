package com.QuantPlatformApplication.QuantPlatformApplication.controller;

import com.QuantPlatformApplication.QuantPlatformApplication.security.PaperOperator;
import com.QuantPlatformApplication.QuantPlatformApplication.service.quotes.QuoteSession;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/paper/quote-session")
@RequiredArgsConstructor
public class QuoteSessionController {
    private final QuoteSession session;
    private final PaperOperator operator;

    @GetMapping
    public QuoteSession.Status status() { return session.status(); }

    @PostMapping("/start")
    public QuoteSession.Status start(Authentication auth) {
        operator.require(auth);
        return session.control(true);
    }

    @PostMapping("/stop")
    public QuoteSession.Status stop(Authentication auth) {
        operator.require(auth);
        return session.control(false);
    }
}
