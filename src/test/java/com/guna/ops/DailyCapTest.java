package com.guna.ops;

import static com.guna.FixedClockConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.guna.FixedClockConfiguration;
import com.guna.TestcontainersConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * 하루 생성 상한 (R-51, R-52). 지금은 2026-12-17 12:00(한국 시간)이고, 한국 시간 자정은 2026-12-16T15:00Z다. 답 만들기가 멈추는 것은
 * {@code interpret.AnswerWorkCapTest}에서 본다.
 */
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "guna.generation.daily-cap=2")
class DailyCapTest {

  private static final Instant KOREAN_MIDNIGHT = Instant.parse("2026-12-16T15:00:00Z");

  @LocalServerPort int port;
  @Autowired DailyCap cap;
  @Autowired JdbcClient jdbc;

  private final HttpClient http = HttpClient.newHttpClient();

  @BeforeEach
  void reset() {
    jdbc.sql("DELETE FROM llm_calls").update();
  }

  @Test
  @DisplayName("한국 시간 자정부터 부른 횟수만 센다. 실패한 호출도 센다 (R-51)")
  void countsFromKoreanMidnight() {
    call(KOREAN_MIDNIGHT.minusMillis(1), "ok");
    call(KOREAN_MIDNIGHT, "error");

    assertThat(cap.today()).isEqualTo(1);
    assertThat(cap.reached()).isFalse();

    call(NOW, "format_error");
    assertThat(cap.reached()).isTrue();
  }

  @Test
  @DisplayName("상한에 닿으면 새 세션을 만들지 않고 503과 서버 오류 문장을 준다. 글이 비었으면 400을 먼저 준다 (R-52)")
  void refusesNewSession() throws Exception {
    call(NOW, "ok");
    call(NOW, "ok");

    HttpResponse<String> refused =
        post("/api/sessions", "{\"name\":\"민수\",\"text\":\"A가 쓴 글입니다\"}");
    assertThat(refused.statusCode()).isEqualTo(503);
    assertThat(refused.body()).contains("잠시 문제가 생겼어요. 잠시 뒤 다시 시도해주세요.");
    assertThat(post("/api/sessions", "{\"name\":\"민수\",\"text\":\"\"}").statusCode())
        .isEqualTo(400);

    jdbc.sql("DELETE FROM llm_calls").update();
    assertThat(post("/api/sessions", "{\"name\":\"민수\",\"text\":\"A가 쓴 글입니다\"}").statusCode())
        .isEqualTo(201);
  }

  @Test
  @DisplayName("상한의 warn-at 비율과 상한에 처음 닿으면 운영자에게 하루 한 번씩 알린다")
  void alertsOncePerDay() {
    DailyCap five =
        new DailyCap(jdbc, new GenerationLimits(5, 0.8), Clock.fixed(NOW, ZoneOffset.UTC));
    try (SentryEvents events = SentryEvents.start()) {
      calls(3);
      assertThat(five.reached()).isFalse();
      assertThat(events.all()).isEmpty();

      calls(1);
      assertThat(five.reached()).isFalse();
      assertThat(five.reached()).isFalse();
      assertThat(events.all()).hasSize(1);
      assertThat(events.all().get(0))
          .contains("하루 상한의 80%에 닿음: 2026-12-17 4/5")
          .contains("\"fingerprint\":[\"daily-cap\",\"warn\",\"2026-12-17\"]");

      calls(1);
      assertThat(five.reached()).isTrue();
      assertThat(five.reached()).isTrue();
      List<String> sent = events.all();
      assertThat(sent).hasSize(2);
      assertThat(sent.get(1))
          .contains("하루 상한에 닿음: 2026-12-17 5/5")
          .contains("\"fingerprint\":[\"daily-cap\",\"cap\",\"2026-12-17\"]");
    }
  }

  @Test
  @DisplayName("한국 시간으로 날이 바뀌면 다시 알린다")
  void alertsAgainNextDay() {
    Instant tomorrow = KOREAN_MIDNIGHT.plusSeconds(86_400);
    Instant[] now = {NOW};
    Clock clock =
        new Clock() {
          @Override
          public ZoneOffset getZone() {
            return ZoneOffset.UTC;
          }

          @Override
          public Clock withZone(ZoneId zone) {
            return Clock.fixed(now[0], zone);
          }

          @Override
          public Instant instant() {
            return now[0];
          }
        };
    DailyCap two = new DailyCap(jdbc, new GenerationLimits(2, 0.5), clock);
    try (SentryEvents events = SentryEvents.start()) {
      calls(1);
      assertThat(two.reached()).isFalse();
      calls(1);
      assertThat(two.reached()).isTrue();
      assertThat(two.reached()).isTrue();
      assertThat(events.all()).hasSize(2);

      now[0] = tomorrow;
      call(tomorrow, "ok");
      assertThat(two.reached()).isFalse();
      call(tomorrow, "ok");
      assertThat(two.reached()).isTrue();
      List<String> sent = events.all();
      assertThat(sent).hasSize(4);
      assertThat(sent.get(2))
          .contains("하루 상한의 50%에 닿음: 2026-12-18 1/2")
          .contains("\"fingerprint\":[\"daily-cap\",\"warn\",\"2026-12-18\"]");
      assertThat(sent.get(3))
          .contains("하루 상한에 닿음: 2026-12-18 2/2")
          .contains("\"fingerprint\":[\"daily-cap\",\"cap\",\"2026-12-18\"]");
    }
  }

  @Test
  @DisplayName("warn-at은 0보다 크고 1보다 작아야 하고, 알릴 횟수는 상한에 곱해 올림한다")
  void rejectsBadWarnAt() {
    assertThat(new GenerationLimits(100, 0.7).warnCount()).isEqualTo(70);
    assertThat(new GenerationLimits(200, 0.8).warnCount()).isEqualTo(160);
    assertThatThrownBy(() -> new GenerationLimits(5, 1.0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new GenerationLimits(5, 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private void calls(int n) {
    for (int i = 0; i < n; i++) {
      call(NOW, "ok");
    }
  }

  private void call(Instant at, String outcome) {
    jdbc.sql(
            """
            INSERT INTO llm_calls (session_id, model, prompt_version, latency_ms, outcome, created_at)
            VALUES ('s', 'm', 'v', 1, :outcome, :at)
            """)
        .param("outcome", outcome)
        .param("at", Timestamp.from(at))
        .update();
  }

  private HttpResponse<String> post(String path, String body)
      throws IOException, InterruptedException {
    return http.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
