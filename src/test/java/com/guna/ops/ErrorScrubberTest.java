package com.guna.ops;

import static org.assertj.core.api.Assertions.assertThat;

import io.sentry.ISerializer;
import io.sentry.Sentry;
import io.sentry.SentryEvent;
import io.sentry.protocol.Request;
import io.sentry.protocol.User;
import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 실제 SDK로 사건을 만들어, 보내기 직전의 JSON에 사용자 글과 주소, IP가 없는지 본다. 네트워크로는 보내지 않는다. */
class ErrorScrubberTest {

  private static final String TEXT = "어제 약속에 늦어서 서운했어";
  private static final String CAUSE_TEXT = "원인 예외에 섞인 글";
  private static final String SESSION_ID = "s3ss10nSecretId";
  private static final String IP = "203.0.113.7";

  private final List<String> before = new ArrayList<>();
  private final List<String> after = new ArrayList<>();

  @BeforeEach
  void setUp() {
    ErrorScrubber scrubber = new ErrorScrubber();
    Sentry.init(options -> {
      options.setDsn("https://key@example.invalid/1");
      options.addInAppInclude("com.guna");
      ISerializer serializer = options.getSerializer();
      options.setBeforeSend((event, hint) -> {
        before.add(json(serializer, event));
        after.add(json(serializer, scrubber.execute(event, hint)));
        // 보내지 않는다.
        return null;
      });
    });
    Sentry.configureScope(scope -> {
      Request request = new Request();
      request.setUrl("https://guna.fly.dev/s/" + SESSION_ID);
      request.setHeaders(Map.of("Fly-Client-IP", IP));
      request.setData(TEXT);
      scope.setRequest(request);
      User user = new User();
      user.setIpAddress(IP);
      scope.setUser(user);
      scope.setExtra("note", TEXT);
      scope.setTransaction("GET /s/" + SESSION_ID);
    });
    Sentry.addBreadcrumb("요청 받음: " + TEXT);
  }

  @AfterEach
  void tearDown() {
    Sentry.close();
  }

  @Test
  @DisplayName("예외를 보낼 때 메시지와 요청 정보는 지우고 예외 종류와 코드 위치는 남긴다")
  void scrubsException() {
    ErrorReports.exception(new IllegalStateException(TEXT, new RuntimeException(CAUSE_TEXT)));

    assertThat(before).singleElement().asString().contains(TEXT, CAUSE_TEXT, SESSION_ID, IP);
    assertThat(after)
        .singleElement()
        .asString()
        .doesNotContain(TEXT, CAUSE_TEXT, SESSION_ID, IP)
        .contains(
            "\"type\":\"IllegalStateException\"",
            "\"type\":\"RuntimeException\"",
            "ErrorScrubberTest",
            "scrubsException");
  }

  @Test
  @DisplayName("운영자 알림은 고정 문장을 그대로 보내고 요청 정보는 지운다")
  void keepsAlertMessage() {
    ErrorReports.alert("AI 호출이 막힘: status=400");

    assertThat(after)
        .singleElement()
        .asString()
        .contains("AI 호출이 막힘: status=400")
        .doesNotContain(TEXT, SESSION_ID, IP);
  }

  private static String json(ISerializer serializer, SentryEvent event) {
    StringWriter out = new StringWriter();
    try {
      serializer.serialize(event, out);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
    return out.toString();
  }
}
