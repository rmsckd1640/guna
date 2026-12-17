package com.guna.interpret;

/** 답 만들기를 시작한다 (설계서 5.1). 상태를 {@code generating}으로 바꾼 요청만 부른다. */
public interface AnswerJobs {

  /**
   * 답 만들기 작업을 넘기고 바로 돌아온다. 예외를 던지지 않는다. 상태는 이미 바뀌어 커밋됐으므로, 여기서 예외가 나면 사용자는 500을 받고 다시 보내도 409를 받는다.
   * 시작하지 못하면 안에서 세션을 {@code error}로 바꾼다.
   *
   * @param generation 상태를 바꿀 때 돌려받은 값. 결과를 저장할 때 같은지 확인한다.
   */
  void start(String sessionId, int generation);
}
