package com.guna.interpret;

import com.guna.interpret.AiCallFailed.Kind;
import java.time.Duration;

/**
 * 키가 없는 local에서 실제 AI 대신 고정 예시 문장을 준다 (설계서 9). 실제 호출처럼 잠시 기다린 뒤 답해, 만드는 중 화면도 확인할 수 있게 한다. 짧은
 * 글(R-67)은 부르기 전에 {@link AnswerWork}가 거르므로 실제 호출과 같게 글 부족이 된다.
 */
class ExampleInterpreter implements Interpreter {

  private final Duration delay;

  ExampleInterpreter(Duration delay) {
    this.delay = delay;
  }

  @Override
  public AiReply interpret(Statements s) {
    try {
      Thread.sleep(delay);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AiCallFailed(Kind.TEMPORARY, 0, e.getClass().getSimpleName());
    }
    String a = s.aName();
    String b = s.bName();
    Answer answer =
        new Answer(
            "ok",
            "",
            new Answer.Side("(예시 결과) " + a + subject(a) + " 왜 그런 마음이었을지 여기에 한 문장으로 나와요."),
            new Answer.Side(b + subject(b) + " 왜 그런 마음이었을지 여기에 한 문장으로 나와요."),
            a + with(a) + " " + b + " 두 사람 모두에게 이렇게 해 보면 좋겠다는 제안이 여기에 한 문장으로 나와요.");
    return new AiReply("end_turn", answer, false, 0, 0, null, null, delay, null);
  }

  @Override
  public String model() {
    return "example";
  }

  @Override
  public String promptVersion() {
    return "example";
  }

  @Override
  public boolean example() {
    return true;
  }

  /** 받침이 있으면 "이", 없으면 "가". */
  static String subject(String name) {
    return hasFinalConsonant(name) ? "이" : "가";
  }

  /** 받침이 있으면 "과", 없으면 "와". */
  static String with(String name) {
    return hasFinalConsonant(name) ? "과" : "와";
  }

  /** 끝 글자가 한글 음절이고 받침이 있는가. 한글이 아니면 받침이 없는 것으로 본다 (설계서 9). */
  static boolean hasFinalConsonant(String name) {
    if (name == null || name.isEmpty()) {
      return false;
    }
    char last = name.charAt(name.length() - 1);
    return last >= '가' && last <= '힣' && (last - '가') % 28 != 0;
  }
}
