package com.guna.interpret;

/** 두 글을 AI에게 보내 답을 받는다. 앱에는 늘 하나가 있다 ({@link AiConfig}). 테스트에서는 가짜로 바꾼다. */
public interface Interpreter {

  /**
   * 한 번 부른다 (SDK의 재시도 포함).
   *
   * @throws AiCallFailed 답을 받지 못했다. 사용자 글이나 답 원문은 담지 않는다.
   */
  AiReply interpret(Statements statements);

  /** 호출 기록(R-70)에 남길 모델 이름. */
  String model();

  /** 호출 기록(R-70)에 남길 지시문 버전. */
  String promptVersion();

  /** 실제 AI 대신 예시 결과를 주는가. 그렇다면 응답에 {@code mock}을 넣어 화면이 알린다 (S-05). */
  default boolean example() {
    return false;
  }
}
