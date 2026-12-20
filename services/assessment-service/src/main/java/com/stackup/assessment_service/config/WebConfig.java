package com.stackup.assessment_service.config;

import com.stackup.assessment_service.common.ratelimit.config.RateLimitProperties;
import com.stackup.assessment_service.common.ratelimit.resolver.RateLimitKeyResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.common.ratelimit.service.RateLimitService;
import com.stackup.assessment_service.common.ratelimit.web.RateLimitInterceptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final ObjectProvider<RateLimitInterceptor> rateLimitInterceptorProvider;

    public WebConfig(ObjectProvider<RateLimitInterceptor> rateLimitInterceptorProvider) {
        this.rateLimitInterceptorProvider = rateLimitInterceptorProvider;
    }

    @Bean
    @ConditionalOnBean(RateLimitService.class)
    RateLimitInterceptor rateLimitInterceptor(
            RateLimitProperties properties,
            RateLimitService rateLimitService,
            List<RateLimitKeyResolver> keyResolvers,
            UserOrIpKeyResolver defaultKeyResolver,
            ObjectMapper objectMapper) {
        return new RateLimitInterceptor(
                properties,
                rateLimitService,
                keyResolvers,
                defaultKeyResolver,
                objectMapper);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        RateLimitInterceptor rateLimitInterceptor = rateLimitInterceptorProvider.getIfAvailable();
        if (rateLimitInterceptor != null) {
            registry.addInterceptor(rateLimitInterceptor)
                    .addPathPatterns("/**")
                    .excludePathPatterns("/health", "/actuator/**", "/error");
        }
    }
}
