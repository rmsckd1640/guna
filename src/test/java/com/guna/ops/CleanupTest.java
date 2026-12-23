package com.guna.ops;

import static com.guna.FixedClockConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.RecordingAnswerJobs;
import com.guna.TestcontainersConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@Import({
  TestcontainersConfiguration.class,
  FixedClockConfiguration.class,
  RecordingAnswerJobs.class
})
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class CleanupTest {

  private static final Duration DAY = Duration.ofDays(1);

  @LocalServerPort int port;
  @Autowired JdbcClient jdbc;
  @Autowired Cleanup cleanup;

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  @DisplayName("B를 기다리다 3일이 지난 세션은 지우고, 3일이 안 된 세션은 둔다 (R-40)")
  void waitingForB() throws Exception {
    String expired = createAt(NOW.minus(DAY.multipliedBy(3)));
    String fresh = createAt(NOW.minus(DAY.multipliedBy(3)).plusSeconds(1));

    cleanup.run();

    assertThat(exists("sessions", "id", expired)).isFalse();
    assertThat(exists("sessions", "id", fresh)).isTrue();
  }

  @Test
  @DisplayName("링크 기한(7일)이 지나도 보관 기한 전이면 API는 404지만 DB에는 남는다 (R-48)")
  void closedButKept() throws Exception {
    String id =
        session(NOW.minus(DAY.multipliedBy(20)), NOW.minus(DAY), NOW.plus(DAY.multipliedBy(70)));

    cleanup.run();

    assertThat(status(id)).isEqualTo(404);
    assertThat(exists("sessions", "id", id)).isTrue();
  }

  @Test
  @DisplayName("B까지 쓴 세션은 만든 때부터 90일이 지나면 응답과 호출 기록까지 함께 지운다 (R-41)")
  void keptNinetyDays() {
    Instant created = NOW.minus(DAY.multipliedBy(90));
    String expired =
        session(created, created.plus(DAY.multipliedBy(7)), created.plus(DAY.multipliedBy(90)));
    String other =
        session(NOW.minus(DAY), NOW.plus(DAY.multipliedBy(6)), NOW.plus(DAY.multipliedBy(89)));
    for (String id : new String[] {expired, other}) {
      // 응답과 호출 기록 자체는 아직 90일이 안 됐다. 세션을 따라 지워지는지만 본다.
      feedback(id, NOW.minus(DAY));
      llmCall(id, NOW.minus(DAY));
    }

    cleanup.run();

    assertThat(exists("sessions", "id", expired)).isFalse();
    assertThat(exists("feedback", "session_id", expired)).isFalse();
    assertThat(exists("llm_calls", "session_id", expired)).isFalse();
    assertThat(exists("sessions", "id", other)).isTrue();
    assertThat(exists("feedback", "session_id", other)).isTrue();
    assertThat(exists("llm_calls", "session_id", other)).isTrue();
  }

  @Test
  @DisplayName("응답, 의견, 호출 기록, 접속 기록은 남긴 때부터 90일이 지나면 지운다 (R-42, R-43, R-46, R-49)")
  void ninetyDayRecords() {
    String id =
        session(NOW.minus(DAY.multipliedBy(2)), NOW.plus(DAY), NOW.plus(DAY.multipliedBy(88)));
    String otherId =
        session(NOW.minus(DAY.multipliedBy(2)), NOW.plus(DAY), NOW.plus(DAY.multipliedBy(88)));
    Instant old = NOW.minus(DAY.multipliedBy(90));
    Instant recent = old.plusSeconds(1);
    feedback(id, old);
    feedback(otherId, recent);
    llmCall(id, old);
    llmCall(otherId, recent);
    String oldPath = "/old-" + UUID.randomUUID();
    String recentPath = "/recent-" + UUID.randomUUID();
    accessLog(oldPath, old);
    accessLog(recentPath, recent);
    String oldOpinion = "old-" + UUID.randomUUID();
    String recentOpinion = "recent-" + UUID.randomUUID();
    opinion(oldOpinion, old);
    opinion(recentOpinion, recent);

    cleanup.run();

    assertThat(exists("feedback", "session_id", id)).isFalse();
    assertThat(exists("feedback", "session_id", otherId)).isTrue();
    assertThat(exists("llm_calls", "session_id", id)).isFalse();
    assertThat(exists("llm_calls", "session_id", otherId)).isTrue();
    assertThat(exists("access_logs", "path", oldPath)).isFalse();
    assertThat(exists("access_logs", "path", recentPath)).isTrue();
    assertThat(exists("opinions", "text", oldOpinion)).isFalse();
    assertThat(exists("opinions", "text", recentOpinion)).isTrue();
    // 세션은 보관 기한 전이라 그대로다.
    assertThat(exists("sessions", "id", id)).isTrue();
  }

  @Test
  @DisplayName("여러 번 돌아도 결과가 같다. 두 번째는 지울 것이 없다 (설계서 6)")
  void idempotent() {
    Instant created = NOW.minus(DAY.multipliedBy(91));
    session(created, created.plus(DAY.multipliedBy(7)), created.plus(DAY.multipliedBy(90)));

    assertThat(cleanup.run().sessions()).isPositive();
    assertThat(cleanup.run()).isEqualTo(new Cleanup.Deleted(0, 0, 0, 0, 0));
  }

  /** A-01로 만들되, 만든 때를 바꿔 기한을 지난 것처럼 만든다. 기한은 A-01이 정한 3일을 그대로 쓴다. */
  private String createAt(Instant created) throws IOException, InterruptedException {
    HttpResponse<String> res =
        http.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/sessions"))
                .header("Content-Type", "application/json")
                .POST(
                    HttpRequest.BodyPublishers.ofString("{\"name\":\"민수\",\"text\":\"A가 쓴 글입니다\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(res.statusCode()).isEqualTo(201);
    String id = res.body().replaceAll(".*\"id\"\\s*:\\s*\"([^\"]+)\".*", "$1");
    Duration shift = Duration.between(NOW, created);
    jdbc.sql(
            """
            UPDATE sessions SET created_at = created_at + :shift * interval '1 second',
                expires_at = expires_at + :shift * interval '1 second',
                view_until = view_until + :shift * interval '1 second'
            WHERE id = :id
            """)
        .param("shift", shift.toSeconds())
        .param("id", id)
        .update();
    return id;
  }

  private String session(Instant created, Instant viewUntil, Instant expires) {
    String id = UUID.randomUUID().toString().substring(0, 16);
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, b_name, b_text, result_status,
                a_feeling, b_feeling, suggestion, generation, created_at, expires_at, view_until)
            VALUES (:id, 'done', '민수', 'A의 글', '지영', 'B의 글', 'ok',
                'A의 마음', 'B의 마음', '제안', 1, :created, :expires, :viewUntil)
            """)
        .param("id", id)
        .param("created", Timestamp.from(created))
        .param("expires", Timestamp.from(expires))
        .param("viewUntil", Timestamp.from(viewUntil))
        .update();
    return id;
  }

  private void feedback(String sessionId, Instant at) {
    jdbc.sql(
            "INSERT INTO feedback (session_id, who, answer, created_at) VALUES (:id, 'a', 'yes', :at)")
        .param("id", sessionId)
        .param("at", Timestamp.from(at))
        .update();
  }

  private void llmCall(String sessionId, Instant at) {
    jdbc.sql(
            """
            INSERT INTO llm_calls (session_id, model, prompt_version, latency_ms, outcome, created_at)
            VALUES (:id, 'model', 'v', 1, 'ok', :at)
            """)
        .param("id", sessionId)
        .param("at", Timestamp.from(at))
        .update();
  }

  private void opinion(String text, Instant at) {
    jdbc.sql("INSERT INTO opinions (text, created_at) VALUES (:text, :at)")
        .param("text", text)
        .param("at", Timestamp.from(at))
        .update();
  }

  private void accessLog(String path, Instant at) {
    jdbc.sql(
            """
            INSERT INTO access_logs (ip, method, path, status, created_at)
            VALUES ('127.0.0.1', 'GET', :path, 200, :at)
            """)
        .param("path", path)
        .param("at", Timestamp.from(at))
        .update();
  }

  private boolean exists(String table, String column, String value) {
    return jdbc.sql("SELECT count(*) FROM " + table + " WHERE " + column + " = :v")
            .param("v", value)
            .query(Integer.class)
            .single()
        > 0;
  }

  private int status(String id) throws IOException, InterruptedException {
    return http.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/sessions/" + id))
                .build(),
            HttpResponse.BodyHandlers.discarding())
        .statusCode();
  }
}
