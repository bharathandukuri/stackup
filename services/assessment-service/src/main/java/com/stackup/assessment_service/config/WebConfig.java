package com.stackup.assessment_service.config;

import com.stackup.assessment_service.common.captcha.config.CaptchaProperties;
import com.stackup.assessment_service.common.captcha.service.AdaptiveLoginCaptchaService;
import com.stackup.assessment_service.common.captcha.service.CaptchaService;
import com.stackup.assessment_service.common.captcha.web.CaptchaInterceptor;
import com.stackup.assessment_service.common.ratelimit.config.RateLimitProperties;
import com.stackup.assessment_service.common.ratelimit.resolver.ClientIpResolver;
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
    private final ObjectProvider<CaptchaInterceptor> captchaInterceptorProvider;

    public WebConfig(
            ObjectProvider<RateLimitInterceptor> rateLimitInterceptorProvider,
            ObjectProvider<CaptchaInterceptor> captchaInterceptorProvider) {
        this.rateLimitInterceptorProvider = rateLimitInterceptorProvider;
        this.captchaInterceptorProvider = captchaInterceptorProvider;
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

    @Bean
    @ConditionalOnBean({CaptchaService.class, AdaptiveLoginCaptchaService.class})
    CaptchaInterceptor captchaInterceptor(
            CaptchaProperties properties,
            CaptchaService captchaService,
            AdaptiveLoginCaptchaService adaptiveLoginCaptchaService,
            ClientIpResolver clientIpResolver,
            ObjectMapper objectMapper) {
        return new CaptchaInterceptor(
                properties,
                captchaService,
                adaptiveLoginCaptchaService,
                clientIpResolver,
                objectMapper);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        RateLimitInterceptor rateLimitInterceptor = rateLimitInterceptorProvider.getIfAvailable();
        if (rateLimitInterceptor != null) {
            registry.addInterceptor(rateLimitInterceptor)
                    .order(0)
                    .addPathPatterns("/**")
                    .excludePathPatterns("/health", "/actuator/**", "/error");
        }

        CaptchaInterceptor captchaInterceptor = captchaInterceptorProvider.getIfAvailable();
        if (captchaInterceptor != null) {
            registry.addInterceptor(captchaInterceptor)
                    .order(1)
                    .addPathPatterns("/**")
                    .excludePathPatterns("/health", "/actuator/**", "/error");
        }
    }
}
