package com.examiq.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import jakarta.annotation.PostConstruct;

@Configuration
public class DatabaseConfig {

    @Value("${spring.datasource.url}")
    private String dbUrl;

    @PostConstruct
    public void init() {
        System.out.println("ExamIQ Database configured: " + dbUrl);
    }
}