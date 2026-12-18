package com.guna.interpret;

import static com.guna.FixedClockConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.TestcontainersConfiguration;
import com.guna.ops.DailyCap;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 하루 생성 상한 (R-51, R-52). 지금은 2026-12-17 12:00(한국 시간)이고, 한국 시간 자정은 2026-12-16T15:00Z다. */
@Import({
  TestcontainersConfiguration.class,
  FixedClockConfiguration.class,
  AnswerWorkTest.FakeAi.class
})
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {"guna.generation.daily-cap=2", "guna.answer.recover-every=1d"})
class DailyCapTest {

  private static final Instant KOREAN_MIDNIGHT = Instant.parse("2026-12-16T15:00:00Z");
  private static final String LONG_A = "약속에 늦어서 서운했어요";
  private static final String LONG_B = "일이 늦게 끝나서 어쩔 수 없었어요";

  @LocalServerPort int port;
  @Autowired AnswerWork work;
  @Autowired AnswerWorkTest.ScriptedInterpreter ai;
  @Autowired DailyCap cap;
  @Autowired JdbcClient jdbc;

  private final HttpClient http = HttpClient.newHttpClient();

  @BeforeEach
  void reset() {
    jdbc.sql("DELETE FROM llm_calls").update();
    synchronized (ai) {
      ai.script.clear();
      ai.calls = 0;
    }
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
  @DisplayName("상한에 닿으면 AI를 부르지 않고 error(capacity)로 끝내며, 호출 기록을 남기지 않는다 (R-52)")
  void stopsWork() {
    call(NOW, "ok");
    call(NOW, "ok");
    String id = generating();

    work.run(id, 1);

    assertThat(ai.calls).isZero();
    assertThat(row(id)).containsEntry("state", "error").containsEntry("error_code", "capacity");
    assertThat(cap.today()).isEqualTo(2);
  }

  @Test
  @DisplayName("다시 만들기 전에도 상한을 본다. 형식이 깨진 첫 호출로 상한에 닿으면 다시 부르지 않는다")
  void stopsRegeneration() {
    call(NOW, "ok");
    String id = generating();
    ai.then(new AiReply("end_turn", null, true, 10, 20, null, null, Duration.ofSeconds(1), null));

    work.run(id, 1);

    assertThat(ai.calls).isEqualTo(1);
    assertThat(row(id)).containsEntry("state", "error").containsEntry("error_code", "capacity");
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

  private String generating() {
    String id = UUID.randomUUID().toString();
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, b_name, b_text, created_at,
                b_submitted_at, generating_since, generation, expires_at, view_until)
            VALUES (:id, 'generating', 'A', :aText, 'B', :bText, :now, :now, :now, 1,
                :expires, :viewUntil)
            """)
        .param("id", id)
        .param("aText", LONG_A)
        .param("bText", LONG_B)
        .param("now", Timestamp.from(NOW))
        .param("expires", Timestamp.from(NOW.plus(Duration.ofDays(90))))
        .param("viewUntil", Timestamp.from(NOW.plus(Duration.ofDays(5))))
        .update();
    return id;
  }

  private Map<String, Object> row(String id) {
    return jdbc.sql("SELECT state, error_code FROM sessions WHERE id = :id")
        .param("id", id)
        .query()
        .singleRow();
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
