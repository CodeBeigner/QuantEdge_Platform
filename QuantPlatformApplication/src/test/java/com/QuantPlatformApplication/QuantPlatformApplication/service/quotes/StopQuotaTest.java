package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.QuantPlatformApplication.QuantPlatformApplication.interceptor.RateLimitInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class StopQuotaTest {
    @Test void dashboardTrafficCannotConsumeTheAuthenticatedStopQuota() throws Exception {
        var redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String,String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.increment("rate_limit:127.0.0.1")).thenReturn(101L);
        when(values.increment("rate_limit:paper_stop:operator")).thenReturn(1L);
        var guard = new RateLimitInterceptor(redis);
        var req = new MockHttpServletRequest("GET", "/api/v1/paper/quote-session");
        req.setUserPrincipal(() -> "operator");
        assertThat(guard.preHandle(req, new MockHttpServletResponse(), this)).isFalse();
        req.setMethod("POST");
        req.setRequestURI("/api/v1/paper/quote-session/stop");
        assertThat(guard.preHandle(req, new MockHttpServletResponse(), this)).isTrue();
        req.setRequestURI("/api/v1/paper/quote-session/start");
        assertThat(guard.preHandle(req, new MockHttpServletResponse(), this)).isFalse();
    }
}
