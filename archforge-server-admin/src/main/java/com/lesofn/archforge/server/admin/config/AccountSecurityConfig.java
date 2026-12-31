package com.lesofn.archforge.server.admin.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AccountSecurityConfig {
    @Bean
    public Clock accountSecurityClock() {
        return Clock.systemUTC();
    }
}
