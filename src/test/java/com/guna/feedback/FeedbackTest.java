package com.guna.feedback;

import static com.guna.FixedClockConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.RecordingAnswerJobs;
import com.guna.TestcontainersConfiguration;
import com.guna.common.ApiException;
import com.guna.session.SessionService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

@Import({
  TestcontainersConfiguration.class,
  FixedClockConfiguration.class,
  RecordingAnswerJobs.class
})
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class FeedbackTest {

  private static final String NOTE = "화난 게 아니라 서운했던 거예요";

  @LocalServerPort int port;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper json;

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  @DisplayName("결과가 정상인 세션이면 응답을 저장하고 200 {\"ok\": true}만 준다")
  void saves() throws Exception {
    String id = insert("done", "ok", NOW.plus(Duration.ofDays(7)));

    var res = send(id, "{\"who\":\"a\",\"answer\":\"yes\"}");

    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(json.readTree(res.body()).propertyNames()).containsExactly("ok");
    assertThat(json.readTree(res.body()).get("ok").asBoolean()).isTrue();
    Map<String, Object> row = rows(id).getFirst();
    assertThat(row).containsEntry("who", "a").containsEntry("answer", "yes");
    assertThat(row.get("note")).isNull();
    assertThat(instant(row.get("created_at"))).isEqualTo(NOW);
  }

  @Test
  @DisplayName("같은 사람이 다시 보내면 같은 줄을 고치고, 한 줄은 응답에 넣지 않는다 (R-21)")
  void updates() throws Exception {
    String id = insert("done", "ok", NOW.plus(Duration.ofDays(7)));

    assertThat(send(id, "{\"who\":\"b\",\"answer\":\"no\"}").statusCode()).isEqualTo(200);
    var res = send(id, "{\"who\":\"b\",\"answer\":\"no\",\"note\":\"  " + NOTE + " \"}");

    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(res.body()).doesNotContain(NOTE);
    assertThat(rows(id)).hasSize(1);
    assertThat(rows(id).getFirst()).containsEntry("answer", "no").containsEntry("note", NOTE);
  }

  @Test
  @DisplayName("답을 바꿔 보내면 답과 응답 시각이 바뀐다 (R-42)")
  void changesAnswerAndTime() throws Exception {
    String id = insert("done", "ok", NOW.plus(Duration.ofDays(7)));
    send(id, "{\"who\":\"a\",\"answer\":\"yes\"}");
    jdbc.sql("UPDATE feedback SET created_at = :past WHERE session_id = :id")
        .param("past", Timestamp.from(NOW.minus(Duration.ofDays(1))))
        .param("id", id)
        .update();

    assertThat(send(id, "{\"who\":\"a\",\"answer\":\"no\"}").statusCode()).isEqualTo(200);

    assertThat(rows(id)).hasSize(1);
    assertThat(rows(id).getFirst()).containsEntry("answer", "no");
    assertThat(instant(rows(id).getFirst().get("created_at"))).isEqualTo(NOW);
  }

  @Test
  @DisplayName("A와 B의 응답은 따로 저장한다")
  void separatePeople() throws Exception {
    String id = insert("done", "ok", NOW.plus(Duration.ofDays(7)));
    send(id, "{\"who\":\"a\",\"answer\":\"yes\"}");
    send(id, "{\"who\":\"b\",\"answer\":\"no\"}");
    assertThat(rows(id)).extracting(r -> r.get("who")).containsExactly("a", "b");
  }

  @Test
  @DisplayName("한 줄은 300자에서 자르고, 비우면 null로 저장한다 (R-06)")
  void note() throws Exception {
    String id = insert("done", "ok", NOW.plus(Duration.ofDays(7)));

    send(id, "{\"who\":\"a\",\"answer\":\"no\",\"note\":\"" + "가".repeat(400) + "\"}");
    assertThat((String) rows(id).getFirst().get("note")).hasSize(300);

    send(id, "{\"who\":\"a\",\"answer\":\"no\",\"note\":\"   \"}");
    assertThat(rows(id).getFirst().get("note")).isNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"who\":\"c\",\"answer\":\"yes\"}",
        "{\"who\":\"A\",\"answer\":\"yes\"}",
        "{\"who\":\"a\",\"answer\":\"YES\"}",
        "{\"who\":\"a\",\"answer\":\"maybe\"}",
        "{\"answer\":\"yes\"}",
        "{\"who\":\"a\"}",
        "{\"who\":\"a\",\"answer\":[\"yes\"]}"
      })
  @DisplayName("who와 answer가 정해진 값이 아니면 400이고 저장하지 않는다")
  void badValues(String body) throws Exception {
    String id = insert("done", "ok", NOW.plus(Duration.ofDays(7)));
    var res = send(id, body);
    assertThat(res.statusCode()).isEqualTo(400);
    assertThat(detail(res)).isEqualTo(ApiException.DEFAULT_DETAIL);
    assertThat(rows(id)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"waiting", "generating", "error", "insufficient"})
  @DisplayName("결과가 정상으로 나온 세션이 아니면 409이고 저장하지 않는다")
  void notOk(String state) throws Exception {
    String id =
        "insufficient".equals(state)
            ? insert("done", "insufficient", NOW.plus(Duration.ofDays(7)))
            : insert(state, null, NOW.plus(Duration.ofDays(7)));

    var res = send(id, "{\"who\":\"a\",\"answer\":\"yes\"}");

    assertThat(res.statusCode()).isEqualTo(409);
    assertThat(detail(res)).isEqualTo(ApiException.DEFAULT_DETAIL);
    assertThat(rows(id)).isEmpty();
  }

  @Test
  @DisplayName("값이 틀려도 결과가 정상이 아닌 세션이면 400이 409보다 먼저다")
  void badValueBeforeConflict() throws Exception {
    String id = insert("generating", null, NOW.plus(Duration.ofDays(7)));
    assertThat(send(id, "{\"who\":\"c\",\"answer\":\"yes\"}").statusCode()).isEqualTo(400);
  }

  @Test
  @DisplayName("없는 세션과 기한이 지난 세션은 값이 틀려도 404가 먼저다 (R-44, R-48)")
  void notFound() throws Exception {
    var missing = send("nothing-here-123", "{\"who\":\"a\",\"answer\":\"yes\"}");
    assertThat(missing.statusCode()).isEqualTo(404);
    assertThat(detail(missing)).isEqualTo(SessionService.NOT_FOUND);

    String expired = insert("done", "ok", NOW);
    var res = send(expired, "{\"who\":\"c\",\"answer\":\"yes\"}");
    assertThat(res.statusCode()).isEqualTo(404);
    assertThat(send(expired, "{\"who\":\"a\",\"answer\":\"yes\"}").statusCode()).isEqualTo(404);
    assertThat(rows(expired)).isEmpty();
  }

  private String insert(String state, String resultStatus, Instant viewUntil) {
    String id = UUID.randomUUID().toString().substring(0, 16);
    boolean hasB = !"waiting".equals(state);
    boolean ok = "ok".equals(resultStatus);
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, b_name, b_text, result_status,
                a_feeling, b_feeling, suggestion, error_code, generation,
                created_at, expires_at, view_until)
            VALUES (:id, :state, '민수', 'A의 글', :bName, :bText, :resultStatus,
                :feeling, :feeling, :feeling, :errorCode, :generation,
                :created, :expires, :viewUntil)
            """)
        .param("id", id)
        .param("state", state)
        .param("bName", hasB ? "지영" : null)
        .param("bText", hasB ? "B의 글" : null)
        .param("resultStatus", resultStatus)
        .param("feeling", ok ? "마음" : null)
        .param("errorCode", "error".equals(state) ? "temporary" : null)
        .param("generation", hasB ? 1 : 0)
        .param("created", Timestamp.from(NOW.minus(Duration.ofDays(2))))
        .param("expires", Timestamp.from(NOW.plus(Duration.ofDays(88))))
        .param("viewUntil", Timestamp.from(viewUntil))
        .update();
    return id;
  }

  private List<Map<String, Object>> rows(String id) {
    return jdbc.sql("SELECT * FROM feedback WHERE session_id = :id ORDER BY who")
        .param("id", id)
        .query()
        .listOfRows();
  }

  private String detail(HttpResponse<String> res) {
    return json.readTree(res.body()).get("detail").asString();
  }

  private static Instant instant(Object value) {
    return switch (value) {
      case Timestamp t -> t.toInstant();
      case OffsetDateTime o -> o.toInstant();
      default -> throw new IllegalArgumentException(value.getClass().getName());
    };
  }

  private HttpResponse<String> send(String id, String body) throws Exception {
    var req =
        HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/sessions/" + id + "/feedback"))
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofString(body))
            .build();
    return http.send(req, BodyHandlers.ofString());
  }
}
