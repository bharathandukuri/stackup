package com.stackup.assessment_service.common.mail.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Registers scoped HTML and plain-text Thymeleaf template resolvers for outbound emails.
 */
@Configuration
public class MailTemplateConfig {

    private final boolean cacheTemplates;

    public MailTemplateConfig(@Value("${spring.thymeleaf.cache:true}") boolean cacheTemplates) {
        this.cacheTemplates = cacheTemplates;
    }

    @Bean
    public ClassLoaderTemplateResolver mailHtmlTemplateResolver() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resolver.setResolvablePatterns(Set.of("mail/html/*"));
        resolver.setOrder(1);
        resolver.setCheckExistence(true);
        resolver.setCacheable(cacheTemplates);
        return resolver;
    }

    @Bean
    public ClassLoaderTemplateResolver mailTextTemplateResolver() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".txt");
        resolver.setTemplateMode(TemplateMode.TEXT);
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resolver.setResolvablePatterns(Set.of("mail/text/*"));
        resolver.setOrder(2);
        resolver.setCheckExistence(true);
        resolver.setCacheable(cacheTemplates);
        return resolver;
    }
}
