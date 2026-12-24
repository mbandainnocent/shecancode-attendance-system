package com.shecancode.attendence.registration.security;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class TrainerCohortWebConfig implements WebMvcConfigurer {
    private final TrainerCohortAccessInterceptor interceptor;

    public TrainerCohortWebConfig(TrainerCohortAccessInterceptor interceptor) {
        this.interceptor = interceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor).addPathPatterns("/api/v1/**");
    }
}
