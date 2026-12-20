package com.guna.ops;

import io.sentry.Sentry;
import io.sentry.SentryLevel;
import java.util.List;

/**
 * 오류 추적 도구(Sentry)로 보낸다. {@code SENTRY_DSN}이 없으면 아무것도 하지 않는다.
 *
 * <p>보내기 직전에 {@link ErrorScrubber}가 예외 메시지와 요청 정보를 지운다. 로그는 이와 따로 남긴다.
 */
public final class ErrorReports {

  private ErrorReports() {}

  /** 예상하지 못한 예외. 예외 종류와 스택 추적이 올라간다. */
  public static void exception(Throwable e) {
    Sentry.captureException(e);
  }

  /** 운영자가 고쳐야 하는 일. 사용자 글이 없는 문장만 넘긴다. 날짜, 횟수, 상태 코드 같은 값만 붙인다. */
  public static void alert(String message) {
    Sentry.captureMessage(message, SentryLevel.ERROR);
  }

  /**
   * 운영자가 알아야 하는 일. 사용자 글이 없는 문장만 넘긴다. {@link ErrorScrubber}는 이 문장을 지우지 않는다. {@code group}이 같은 것끼리만
   * 한 이슈로 묶어 보낸다. Sentry는 문장 속 숫자와 날짜를 지우고 묶을 수 있어, 날마다 새 이슈(새 메일)가 돼야 하는 알림은 날짜를 {@code group}에
   * 넣는다.
   */
  public static void alert(String message, List<String> group) {
    Sentry.captureMessage(message, SentryLevel.ERROR, scope -> scope.setFingerprint(group));
  }
}
