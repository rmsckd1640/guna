package com.guna.interpret;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * 답 만들기를 가상 스레드에 넘긴다 (설계서 5.1). AI 호출은 대부분 기다리는 시간이라 요청마다 스레드 하나를 쓴다. 동시에 도는 수는 하루 상한(R-51)과 요청 횟수
 * 제한(R-50)이 막는다.
 */
@Component
class ExecutorAnswerJobs implements AnswerJobs, DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(ExecutorAnswerJobs.class);

  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
  private final AnswerWork work;

  ExecutorAnswerJobs(AnswerWork work) {
    this.work = work;
  }

  @Override
  public void start(String sessionId, int generation) {
    try {
      executor.execute(() -> work.run(sessionId, generation));
    } catch (RejectedExecutionException e) {
      // 앱이 꺼지는 중이다. 계약대로 오류로 바꿔 다시 시도할 수 있게 한다.
      log.warn("답 만들기를 시작하지 못함: session={} generation={}", sessionId, generation);
      work.giveUp(sessionId, generation);
    }
  }

  @Override
  public void destroy() {
    executor.shutdown();
  }
}
