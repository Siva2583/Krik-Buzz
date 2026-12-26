package com.krikbuzz.live.ai;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import java.util.concurrent.Executor;
@Configuration
public class AiExecutorConfiguration {
 @Bean(name="commentaryExecutor")
 public Executor commentaryExecutor(){
  ThreadPoolTaskExecutor executor=new ThreadPoolTaskExecutor();executor.setCorePoolSize(2);executor.setMaxPoolSize(2);
  executor.setQueueCapacity(100);executor.setThreadNamePrefix("ball-commentary-");executor.setWaitForTasksToCompleteOnShutdown(false);
  executor.setRejectedExecutionHandler((task,pool)->{throw new java.util.concurrent.RejectedExecutionException("Commentary queue is full");});executor.initialize();return executor;
 }
}
