package com.lesofn.archforge.infrastructure.frame.filter;

import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import java.util.EnumSet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;

/** Authors: sofn Version: 1.0 Created at 15-6-8 23:15. */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class FilterConfigFactory implements WebMvcConfigurer {

    private final ObservationRegistry observationRegistry;
    private final ObjectProvider<Tracer> tracer;
    private final ArchForgeProperties properties;
    private final Environment environment;

    @Bean
    public FilterRegistrationBean<Filter> requestLogChain() {
        FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();
        if (properties.getSecurity().getTrustedProxies().isEmpty() && !environment.matchesProfiles("dev", "test")) {
            log.warn("arch-forge.security.trusted-proxies is empty: behind a reverse proxy every client has the " +
                    "proxy's address, so per-IP rate limits and audit IPs are wrong. Set TRUSTED_PROXIES.");
        }
        Filter headerFilter = new RequestLogFilter(observationRegistry, tracer.getIfAvailable(), properties.getSecurity()
                .getTrustedProxies());
        registration.setFilter(headerFilter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        // 拦截错误转发
        registration.setDispatcherTypes(EnumSet.allOf(DispatcherType.class));
        return registration;
    }

    @Bean
    public FilterRegistrationBean<Filter> headerFilterChain() {
        FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();
        Filter headerFilter = new HeaderResponseFilter();
        registration.setFilter(headerFilter);
        registration.setOrder(Ordered.LOWEST_PRECEDENCE);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<Filter> repeatableFilterChain() {
        FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new RepeatableFilter(properties.getSecurity().getMaxJsonBodyBytes()));
        registration.addUrlPatterns("/*");
        registration.setName("repeatableFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
        return registration;
    }
}
