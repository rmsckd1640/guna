package com.guna.ops;

import static com.guna.FixedClockConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.TestcontainersConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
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
