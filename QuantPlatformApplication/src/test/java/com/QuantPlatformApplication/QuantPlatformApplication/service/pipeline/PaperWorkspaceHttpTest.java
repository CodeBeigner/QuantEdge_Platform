package com.QuantPlatformApplication.QuantPlatformApplication.service.pipeline;

import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.User;
import com.QuantPlatformApplication.QuantPlatformApplication.repository.RiskConfigRepository;
import com.QuantPlatformApplication.QuantPlatformApplication.repository.UserRepository;
import com.QuantPlatformApplication.QuantPlatformApplication.security.JwtTokenProvider;
import com.QuantPlatformApplication.QuantPlatformApplication.service.paper.PaperRiskPolicy;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"server.address=127.0.0.1", "quantedge.paper.local-operator=true",
    "spring.flyway.schemas=paper_http_fixture",
    "spring.datasource.hikari.data-source-properties.currentSchema=paper_http_fixture"})
@AutoConfigureMockMvc
@Transactional
class PaperWorkspaceHttpTest {
    @Autowired MockMvc http;
    @Autowired RiskConfigRepository configs;
    @Autowired UserRepository users;
    @Autowired JwtTokenProvider tokens;
    @Autowired PaperRiskPolicy policy;
    @Autowired org.springframework.jdbc.core.JdbcTemplate db;

    @Test
    void emptyWorkspaceLoadsWithoutCreatingPreferences() throws Exception {
        long before = configs.count();
        http.perform(get("/api/v1/risk-config")).andExpect(status().isOk())
            .andExpect(jsonPath("$.riskPerTradePct").value(0.01))
            .andExpect(jsonPath("$.executionMode").value("AUTONOMOUS"));
        assertThat(configs.count()).isEqualTo(before);
        assertThat(PaperRiskPolicy.parameters(policy.current()).getMinRiskRewardRatio()).isEqualTo(3);
        http.perform(get("/api/v1/system/health")).andExpect(status().isOk())
            .andExpect(jsonPath("$.components.account.balance").value(500))
            .andExpect(jsonPath("$.components.account.dailyRealizedLoss").value(0))
            .andExpect(jsonPath("$.components.telegram.status").value("DISABLED"));
        http.perform(get("/api/v1/paper/metrics")).andExpect(status().isOk())
            .andExpect(jsonPath("$.metrics.observedDays").value(0))
            .andExpect(jsonPath("$.gate.drawdownPass").value(false));
        http.perform(get("/api/v1/paper/metrics").param("windowDays", "366")).andExpect(status().isBadRequest());
    }

    @Test
    void quoteControlRequiresOperatorAndNeverArmsWithoutFreshData() throws Exception {
        var endpoint = "/api/v1/paper/quote-session";
        http.perform(post(endpoint + "/start")).andExpect(status().isUnauthorized());
        users.saveAndFlush(User.builder().name("Operator").email("operator@example.invalid").passwordHash("unused").build());
        users.saveAndFlush(User.builder().name("Viewer").email("viewer@example.invalid").passwordHash("unused").build());
        String viewer = "Bearer " + tokens.generateToken("viewer@example.invalid");
        String operator = "Bearer " + tokens.generateToken("operator@example.invalid");
        http.perform(post(endpoint + "/stop").header("Authorization", viewer)).andExpect(status().isForbidden());
        http.perform(post(endpoint + "/start").header("Authorization", operator)).andExpect(status().isConflict());
        http.perform(post(endpoint + "/stop").header("Authorization", operator)).andExpect(status().isOk())
            .andExpect(jsonPath("$.armed").value(false));
    }

    @Test
    void replaysTwelveCompleteDaysFromTheCache() throws Exception {
        db.update("""
            INSERT INTO market_data (time,symbol,timeframe,open,high,low,close,volume)
            SELECT t,'FIXTUREUSDT','15m',100,100,100,100,1
            FROM generate_series(timestamptz '2024-01-01 00:00Z', timestamptz '2024-01-12 23:45Z', interval '15 minutes') t
            """);
        http.perform(post("/api/v1/backtests/multi-tf").contentType(MediaType.APPLICATION_JSON)
            .content("{\"symbol\":\"FIXTUREUSDT\",\"startDate\":\"2024-01-01\",\"endDate\":\"2024-01-12\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.initialCapital").value(500))
            .andExpect(jsonPath("$.finalCapital").value(500)).andExpect(jsonPath("$.totalTrades").value(0));
    }

    @Test
    void operatorSaveChangesNextTickPolicyAndInvalidEditsLeaveItIntact() throws Exception {
        String principal = "paper-fixture@example.invalid";
        users.saveAndFlush(User.builder().name("Fixture").email(principal).passwordHash("unused").build());
        String auth = "Bearer " + tokens.generateToken(principal);
        var url = "/api/v1/risk-config";
        http.perform(put(url).contentType(MediaType.APPLICATION_JSON)
            .content("{\"riskPerTradePct\":0.025}")).andExpect(status().isUnauthorized());
        http.perform(put(url).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
            .content("{\"riskPerTradePct\":0.025,\"executionMode\":\"HUMAN_IN_LOOP\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.riskPerTradePct").value(0.025));
        http.perform(put(url).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
            .content("{\"riskPerTradePct\":2.5}")).andExpect(status().isBadRequest());
        assertThat(PaperRiskPolicy.parameters(policy.current()).getRiskPerTradePct()).isEqualTo(0.025);
        assertThat(policy.current().getExecutionMode()).isEqualTo("HUMAN_IN_LOOP");
    }
}
