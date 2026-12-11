package com.QuantPlatformApplication.QuantPlatformApplication.controller;

import com.QuantPlatformApplication.QuantPlatformApplication.model.dto.RiskConfigRequest;
import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.RiskConfig;
import com.QuantPlatformApplication.QuantPlatformApplication.security.PaperOperator;
import com.QuantPlatformApplication.QuantPlatformApplication.service.paper.PaperRiskPolicy;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/risk-config")
@RequiredArgsConstructor
public class RiskConfigController {
    private final PaperRiskPolicy policy;
    private final PaperOperator operator;

    @GetMapping
    public RiskConfig getRiskConfig() {
        return policy.current();
    }

    @PutMapping
    public RiskConfig updateRiskConfig(@Valid @RequestBody RiskConfigRequest request, Authentication auth) {
        operator.require(auth);
        return policy.update(request);
    }
}
