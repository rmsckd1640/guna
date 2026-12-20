package com.guna.ops;

import io.sentry.Sentry;
import io.sentry.SentryLevel;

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

  /** 운영자가 고쳐야 하는 일. 사용자 글이 없는 고정 문장만 넘긴다. */
  public static void alert(String message) {
    Sentry.captureMessage(message, SentryLevel.ERROR);
  }
}
