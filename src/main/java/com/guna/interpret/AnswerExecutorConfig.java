package com.guna.interpret;

import org.springframework.boot.task.SimpleAsyncTaskExecutorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

/** 답 만들기 실행기 (설계서 5.1, 5.4). */
@Configuration(proxyBeanMethods = false)
class AnswerExecutorConfig {

  /**
   * 부트가 주는 빌더로 만들어 {@code spring.threads.virtual}(가상 스레드)과 {@code
   * spring.task.execution.shutdown}(꺼질 때 기다리는 시간)이 그대로 붙는다. 앱이 꺼질 때 이 실행기가 도는 작업을 기다리는 동안 AI를 부르고
   * 결과를 저장할 수 있도록, DB 연결과 AI 호출 객체보다 먼저 닫히게 한다. 부트의 {@code applicationTaskExecutor}를 그대로 쓰면 DB 연결이
   * 먼저 닫혀 기다린 작업이 저장하지 못한다.
   */
  @Bean
  @DependsOn({"dataSource", "interpreter"})
  SimpleAsyncTaskExecutor answerExecutor(SimpleAsyncTaskExecutorBuilder builder) {
    return builder.threadNamePrefix("answer-").build();
  }
}
