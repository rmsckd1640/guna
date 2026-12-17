package com.guna.interpret;

import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;

/**
 * 답 만들기를 실행기({@link AnswerExecutorConfig})에 넘긴다 (설계서 5.1). 가상 스레드({@code
 * spring.threads.virtual.enabled})라 작업마다 스레드 하나를 쓴다. 동시에 도는 수는 하루 상한(R-51)과 요청 횟수 제한(R-50)이 막는다. 앱이
 * 꺼질 때는 {@code spring.task.execution.shutdown}에 정한 시간만큼 도는 작업을 기다린다.
 */
@Component
class ExecutorAnswerJobs implements AnswerJobs {

  private static final Logger log = LoggerFactory.getLogger(ExecutorAnswerJobs.class);

  private final TaskExecutor executor;
  private final AnswerWork work;

  ExecutorAnswerJobs(@Qualifier("answerExecutor") TaskExecutor executor, AnswerWork work) {
    this.executor = executor;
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
}
