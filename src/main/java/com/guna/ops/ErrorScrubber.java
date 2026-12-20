package com.guna.ops;

import io.sentry.Hint;
import io.sentry.SentryEvent;
import io.sentry.SentryOptions;
import io.sentry.protocol.SentryException;
import org.springframework.stereotype.Component;

/**
 * 오류 추적 도구로 보내기 직전에 사용자 글이 섞일 수 있는 칸을 지운다 (R-22, R-23, 개발 규칙 6).
 *
 * <p>예외 메시지(원인 예외 포함), 요청 주소와 머리글(세션 번호, IP), 사용자, 지난 기록(breadcrumb), 덧붙인 값을 지운다. 예외 종류와 스택 추적의 코드
 * 위치는 남긴다.
 */
@Component
public class ErrorScrubber implements SentryOptions.BeforeSendCallback {

  @Override
  public SentryEvent execute(SentryEvent event, Hint hint) {
    if (event.getExceptions() != null) {
      for (SentryException exception : event.getExceptions()) {
        exception.setValue(null);
      }
    }
    event.setRequest(null);
    event.setUser(null);
    event.setBreadcrumbs(null);
    event.setExtras(null);
    // 요청 주소가 들어갈 수 있다. 어느 API인지는 스택 추적으로 안다.
    event.setTransaction(null);
    return event;
  }
}
