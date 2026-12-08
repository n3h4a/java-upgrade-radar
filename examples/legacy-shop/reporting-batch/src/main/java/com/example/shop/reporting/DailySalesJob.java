package com.example.shop.reporting;

import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.configuration.annotation.EnableBatchProcessing;
import org.springframework.batch.core.configuration.annotation.JobBuilderFactory;
import org.springframework.batch.core.configuration.annotation.StepBuilderFactory;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableBatchProcessing
public class DailySalesJob {

    @Bean
    public Job dailySales(JobBuilderFactory jobs, Step summarise) {
        return jobs.get("dailySales").start(summarise).build();
    }

    @Bean
    public Step summarise(StepBuilderFactory steps) {
        return steps.get("summarise").tasklet((contribution, context) -> RepeatStatus.FINISHED).build();
    }
}
