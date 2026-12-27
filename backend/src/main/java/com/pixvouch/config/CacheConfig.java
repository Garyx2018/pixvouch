package com.pixvouch.config;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableCaching
public class CacheConfig {

    public static final String PROJECT_REVIEWS_CACHE = "projectReviews";
    public static final String WEEKLY_REPORTS_CACHE = "weeklyReports";

    @Bean
    public CacheManager cacheManager() {
        return new ConcurrentMapCacheManager(
                PROJECT_REVIEWS_CACHE,
                WEEKLY_REPORTS_CACHE
        );
    }
}
