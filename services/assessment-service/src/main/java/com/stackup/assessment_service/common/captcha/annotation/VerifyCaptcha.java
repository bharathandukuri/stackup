package com.stackup.assessment_service.common.captcha.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires a valid CAPTCHA token header ({@code X-Captcha-Token}) when CAPTCHA verification is enabled.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface VerifyCaptcha {

    /**
     * Expected widget action identifier (for example {@code login} or {@code register}).
     */
    String action() default "";

    /**
     * When {@code true}, enforcement triggers only after adaptive risk checks require CAPTCHA.
     */
    boolean adaptive() default false;
}
