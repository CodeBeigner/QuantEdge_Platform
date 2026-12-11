package com.QuantPlatformApplication.QuantPlatformApplication.controller;

import com.QuantPlatformApplication.QuantPlatformApplication.model.dto.RiskConfigRequest;
import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.RiskConfig;
import com.QuantPlatformApplication.QuantPlatformApplication.repository.UserRepository;
import com.QuantPlatformApplication.QuantPlatformApplication.service.paper.PaperRiskPolicy;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/risk-config")
@RequiredArgsConstructor
public class RiskConfigController {
    private final PaperRiskPolicy policy;
    private final UserRepository users;

    @Value("${quantedge.paper.local-operator:false}")
    private boolean localOperator;

    @Value("${server.address:}")
    private String bindAddress;

    @GetMapping
    public RiskConfig getRiskConfig() {
        return policy.current();
    }

    @PutMapping
    public RiskConfig updateRiskConfig(@Valid @RequestBody RiskConfigRequest request, Authentication auth) {
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (!admin && !(localOperator && "127.0.0.1".equals(bindAddress)
                && users.findFirstByIdGreaterThanOrderByIdAsc(0L)
                    .map(u -> u.getEmail().equals(auth.getName())).orElse(false))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the paper workspace operator can change risk limits");
        }
        return policy.update(request);
    }
}
