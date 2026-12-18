package com.guna.interpret;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * AI 답이 정해진 형식인지 본다 (설계서 5.3). structured outputs는 칸이 있는지만 보장하고 칸 안의 내용은 보장하지 않는다. 잘라서 고쳐 쓰지 않고, 맞지
 * 않으면 형식 실패로 본다. 영어가 섞였는지는 보지 않는다. 별칭이 영어일 수 있기 때문이다.
 */
public final class AnswerCheck {

  /** 칸 안에 있으면 안 되는 글자. 실제로 {@code ','b':null}</br>} 같은 글자가 섞여 나왔다 (설계서 5.2의 측정). */
  private static final Pattern BROKEN = Pattern.compile("[{}<>]");

  /** 줄바꿈과 탭을 뺀 제어 문자. 널 문자는 Postgres text에 넣을 수 없어 저장이 실패했다 (T-35). */
  private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}&&[^\\n\\r\\t]]");

  /**
   * 형식이 맞지 않는 이유. 로그와 지시문 시험에 남긴다. 글 내용은 담지 않는다 (R-22).
   *
   * @param reason {@code json}, {@code status}, {@code blank}, {@code control}, {@code bracket}
   * @param field 걸린 칸({@code a_feeling}, {@code b_feeling}, {@code suggestion}). 칸과 상관없으면 {@code
   *     null}
   */
  public record Problem(String reason, String field) {}

  private AnswerCheck() {}

  /** {@code ok}, {@code insufficient} 중 하나. 대소문자는 보장되지 않으므로 소문자로 바꿔 본다. 맞지 않으면 {@code null}. */
  public static String status(Answer answer) {
    if (answer == null || answer.status() == null) {
      return null;
    }
    String status = answer.status().strip().toLowerCase(Locale.ROOT);
    return status.equals("ok") || status.equals("insufficient") ? status : null;
  }

  /** 화면에 그대로 보여도 되는 답인가. */
  public static boolean wellFormed(Answer answer) {
    return problem(answer) == null;
  }

  /** 형식이 맞으면 {@code null}. {@code insufficient}는 마음과 제안을 쓰지 않으므로 칸을 보지 않는다. */
  public static Problem problem(Answer answer) {
    String status = status(answer);
    if (status == null) {
      return new Problem("status", null);
    }
    if (status.equals("insufficient")) {
      return null;
    }
    Problem a = field("a_feeling", answer.a() == null ? null : answer.a().feeling());
    if (a != null) {
      return a;
    }
    Problem b = field("b_feeling", answer.b() == null ? null : answer.b().feeling());
    return b != null ? b : field("suggestion", answer.suggestion());
  }

  private static Problem field(String name, String text) {
    if (text == null || text.isBlank()) {
      return new Problem("blank", name);
    }
    if (CONTROL.matcher(text).find()) {
      return new Problem("control", name);
    }
    if (BROKEN.matcher(text).find()) {
      return new Problem("bracket", name);
    }
    return null;
  }
}
