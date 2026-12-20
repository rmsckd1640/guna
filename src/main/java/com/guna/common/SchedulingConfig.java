package com.guna.common;

import com.guna.ops.ErrorReports;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.task.SimpleAsyncTaskSchedulerCustomizer;
import org.springframework.boot.task.ThreadPoolTaskSchedulerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.ErrorHandler;

/** 예약 작업(설계서 6장)을 켠다. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfig {

  private static final Logger log = LoggerFactory.getLogger(SchedulingConfig.class);

  /** 예약 작업이 실패하면 예외 클래스 이름만 로그에 남기고 오류 추적 도구로 보낸다. 스프링의 기본 처리는 예외 메시지까지 로그에 찍는다 (개발 규칙 6). */
  private static final ErrorHandler REPORT =
      e -> {
        log.error("예약 작업 실패: {}", e.getClass().getName());
        ErrorReports.exception(e);
      };

  // 가상 스레드를 켜면 SimpleAsyncTaskScheduler를, 끄면 ThreadPoolTaskScheduler를 쓴다. 둘 다 맞춘다.
  @Bean
  SimpleAsyncTaskSchedulerCustomizer reportScheduledErrors() {
    return scheduler -> scheduler.setErrorHandler(REPORT);
  }

  @Bean
  ThreadPoolTaskSchedulerCustomizer reportScheduledErrorsOnPool() {
    return scheduler -> scheduler.setErrorHandler(REPORT);
  }
}
