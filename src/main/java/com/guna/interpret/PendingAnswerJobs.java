package com.guna.interpret;

import org.springframework.stereotype.Component;

/** 답 만들기가 아직 없어 아무것도 하지 않는다. T-31에서 실제 작업으로 바꾼다. */
@Component
class PendingAnswerJobs implements AnswerJobs {

  @Override
  public void start(String sessionId, int generation) {}
}
