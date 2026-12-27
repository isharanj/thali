package com.thali.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Shows the landing page at "/". Without this, Spring Boot would answer with index.html, which is the restaurant list.
 * A forward happens inside the server, so the address bar keeps showing "/".
 */
@Configuration
public class FrontPageConfig implements WebMvcConfigurer {

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/").setViewName("forward:/tour.html");
    }
}
