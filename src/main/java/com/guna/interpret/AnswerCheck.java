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

  private AnswerCheck() {}

  /** {@code ok}, {@code insufficient} 중 하나. 대소문자는 보장되지 않으므로 소문자로 바꿔 본다. 맞지 않으면 {@code null}. */
  public static String status(Answer answer) {
    if (answer == null || answer.status() == null) {
      return null;
    }
    String status = answer.status().strip().toLowerCase(Locale.ROOT);
    return status.equals("ok") || status.equals("insufficient") ? status : null;
  }

  /** 화면에 그대로 보여도 되는 답인가. {@code insufficient}는 마음과 제안을 쓰지 않으므로 칸을 보지 않는다. */
  public static boolean wellFormed(Answer answer) {
    String status = status(answer);
    if (status == null) {
      return false;
    }
    if (status.equals("insufficient")) {
      return true;
    }
    return answer.a() != null
        && answer.b() != null
        && fine(answer.a().feeling())
        && fine(answer.b().feeling())
        && fine(answer.suggestion());
  }

  private static boolean fine(String text) {
    return text != null && !text.isBlank() && !BROKEN.matcher(text).find();
  }
}
