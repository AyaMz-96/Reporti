package com.example.Reporti.ai;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Runs the AI work (duplicate check) on its own small thread pool, so a slow Gemini call never
 * delays the citizen who just submitted a report.
 */
@Configuration
@EnableAsync
public class AiConfig {

    @Bean(name = "aiExecutor")
    public TaskExecutor aiExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("reporti-ai-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(3);
        executor.setQueueCapacity(50);
        return executor;
    }
}
