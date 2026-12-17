package com.example.tukumo_tyou;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class TrashRetentionConfiguration {
    @Bean
    Clock tokyoClock() { return TrashRetentionPolicy.systemClock(); }
}
