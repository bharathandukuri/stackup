package com.stackup.assessment_service.common.ratelimit.config;

import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Configuration properties for rate limiting, default fallback policy,
 * and per-rule environment overrides under {@code app.rate-limit.rules.<name>}.
 */
@Validated
@ConfigurationProperties(prefix = "app.rate-limit")
public class RateLimitProperties {

    private boolean enabled = true;
    private boolean failClosed = true;
    private boolean includeHeaders = true;

    @Valid
    @NotNull
    private DefaultRule defaultRule = new DefaultRule();

    private Map<String, @Valid RuleOverride> rules = new LinkedHashMap<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isFailClosed() {
        return failClosed;
    }

    public void setFailClosed(boolean failClosed) {
        this.failClosed = failClosed;
    }

    public boolean isIncludeHeaders() {
        return includeHeaders;
    }

    public void setIncludeHeaders(boolean includeHeaders) {
        this.includeHeaders = includeHeaders;
    }

    public DefaultRule getDefaultRule() {
        return defaultRule;
    }

    public void setDefaultRule(DefaultRule defaultRule) {
        this.defaultRule = defaultRule != null ? defaultRule : new DefaultRule();
    }

    public Map<String, RuleOverride> getRules() {
        return rules;
    }

    public void setRules(Map<String, RuleOverride> rules) {
        this.rules = rules != null ? rules : new LinkedHashMap<>();
    }

    public boolean resolveFailClosed(RateLimitFailMode failMode) {
        if (failMode == RateLimitFailMode.FAIL_CLOSED) {
            return true;
        }
        if (failMode == RateLimitFailMode.FAIL_OPEN) {
            return false;
        }
        return failClosed;
    }

    public static class DefaultRule {

        private boolean enabled = true;
        @NotNull
        private RateLimitAlgorithm algorithm = RateLimitAlgorithm.TOKEN_BUCKET;
        @Positive
        private int limit = 60;
        @NotNull
        private Duration window = Duration.ofMinutes(1);
        @Positive
        private int refillTokens = 60;
        @NotNull
        private RateLimitFailMode failMode = RateLimitFailMode.FAIL_OPEN;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public RateLimitAlgorithm getAlgorithm() {
            return algorithm;
        }

        public void setAlgorithm(RateLimitAlgorithm algorithm) {
            this.algorithm = algorithm;
        }

        public int getLimit() {
            return limit;
        }

        public void setLimit(int limit) {
            this.limit = limit;
        }

        public Duration getWindow() {
            return window;
        }

        public void setWindow(Duration window) {
            this.window = window;
        }

        public int getRefillTokens() {
            return refillTokens;
        }

        public void setRefillTokens(int refillTokens) {
            this.refillTokens = refillTokens;
        }

        public RateLimitFailMode getFailMode() {
            return failMode;
        }

        public void setFailMode(RateLimitFailMode failMode) {
            this.failMode = failMode;
        }
    }

    public static class RuleOverride {

        @Positive
        private Integer limit;
        private Duration window;
        @Positive
        private Integer refillTokens;
        private RateLimitFailMode failMode;
        private Boolean enabled;

        public Integer getLimit() {
            return limit;
        }

        public void setLimit(Integer limit) {
            this.limit = limit;
        }

        public Duration getWindow() {
            return window;
        }

        public void setWindow(Duration window) {
            this.window = window;
        }

        public Integer getRefillTokens() {
            return refillTokens;
        }

        public void setRefillTokens(Integer refillTokens) {
            this.refillTokens = refillTokens;
        }

        public RateLimitFailMode getFailMode() {
            return failMode;
        }

        public void setFailMode(RateLimitFailMode failMode) {
            this.failMode = failMode;
        }

        public Boolean getEnabled() {
            return enabled;
        }

        public void setEnabled(Boolean enabled) {
            this.enabled = enabled;
        }
    }
}
