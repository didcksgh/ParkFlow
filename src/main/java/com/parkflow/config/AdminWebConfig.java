package com.parkflow.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.parkflow.api.auth.AdminKeyInterceptor;

@Configuration
public class AdminWebConfig implements WebMvcConfigurer {
    private final AdminKeyInterceptor adminKeyInterceptor;

    public AdminWebConfig(
        @Value("${parkflow.admin.key:}") String adminKey
    ) {
        this.adminKeyInterceptor = new AdminKeyInterceptor(adminKey);

    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(adminKeyInterceptor)
            .addPathPatterns("/lots/**", "/admin/**");
    }
}
