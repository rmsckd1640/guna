package com.guna.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.ops.SentryEvents;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ErrorPageReportTest {

  private static final String TEXT = "필터 예외에 섞인 글";

  @Test
  @DisplayName("필터에서 난 예외가 /error로 오면 메시지를 지워 오류 추적으로 보낸다 (설계서 8)")
  void reportsFilterException() {
    try (SentryEvents events = SentryEvents.start()) {
      MockHttpServletRequest request = new MockHttpServletRequest();
      request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 500);
      request.setAttribute(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException(TEXT));

      new ErrorPageController().error(request);

      assertThat(events.all())
          .singleElement()
          .asString()
          .contains("\"type\":\"IllegalStateException\"")
          .doesNotContain(TEXT);
    }
  }

  @Test
  @DisplayName("예외 없이 상태 코드만 온 오류(404 등)는 보내지 않는다")
  void ignoresPlainStatus() {
    try (SentryEvents events = SentryEvents.start()) {
      MockHttpServletRequest request = new MockHttpServletRequest();
      request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 404);

      new ErrorPageController().error(request);

      assertThat(events.all()).isEmpty();
    }
  }
}
