package com.guna.interpret;

/** 두 글을 AI에게 보내 답을 받는다. 테스트에서는 가짜로 바꾼다. */
public interface Interpreter {

  /**
   * 한 번 부른다 (SDK의 재시도 포함).
   *
   * @throws AiCallFailed 답을 받지 못했다. 사용자 글이나 답 원문은 담지 않는다.
   */
  AiReply interpret(Statements statements);
}
