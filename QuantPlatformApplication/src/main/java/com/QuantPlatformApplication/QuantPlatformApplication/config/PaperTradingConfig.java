package com.QuantPlatformApplication.QuantPlatformApplication.config;

import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.RiskParameters;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration for paper trading orchestration.
 * Provides default RiskParameters bean for injection into MarketTickScheduler.
 */
@Configuration
public class PaperTradingConfig {

    @Configuration
    @org.springframework.scheduling.annotation.EnableScheduling
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = "quantedge.scheduling.enabled", havingValue = "true", matchIfMissing = true)
    static class Scheduling {}

    @Bean
    public RiskParameters riskParameters() {
        return RiskParameters.builder().build();
    }
}
