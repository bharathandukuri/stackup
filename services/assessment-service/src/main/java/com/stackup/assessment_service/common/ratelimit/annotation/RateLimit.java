package com.stackup.assessment_service.common.ratelimit.annotation;

import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.RateLimitKeyResolver;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.temporal.ChronoUnit;

/**
 * Declares a Redis-backed rate limit rule on a controller class or handler method.
 * Multiple annotations can be stacked on the same handler and are evaluated in declaration order.
 */
@Repeatable(RateLimits.class)
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimit {

    String name() default "";

    RateLimitAlgorithm algorithm() default RateLimitAlgorithm.TOKEN_BUCKET;

    int limit();

    long window();

    ChronoUnit unit() default ChronoUnit.MINUTES;

    int refillTokens() default -1;

    RateLimitFailMode failMode() default RateLimitFailMode.DEFAULT;

    /**
     * Key resolver bean class. Defaults to {@link RateLimitKeyResolver} sentinel,
     * which selects {@code UserOrIpKeyResolver}.
     */
    Class<? extends RateLimitKeyResolver> keyResolver() default RateLimitKeyResolver.class;
}
