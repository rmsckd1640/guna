package com.guna.session;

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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Import({
  TestcontainersConfiguration.class,
  FixedClockConfiguration.class,
  RecordingAnswerJobs.class
})
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class GetSessionTest {

  private static final String A_TEXT = "A가 쓴 비밀 글";
  private static final String B_TEXT = "B가 쓴 비밀 글";
  private static final String NOTE = "응답에 덧붙인 한 줄";

  @LocalServerPort int port;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper json;

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  @DisplayName("B를 기다리는 세션은 waiting, bName·error·result는 null")
  void waiting() throws Exception {
    String id = insert("waiting", null, null, null);
    JsonNode body = getOk(id);
    assertThat(body.propertyNames())
        // 테스트에는 키가 없어 예시 결과 모드라 mock이 붙는다 (개발 규칙 8).
        .containsExactly("id", "state", "aName", "bName", "error", "result", "mock");
    assertThat(body.get("id").asString()).isEqualTo(id);
    assertThat(body.get("state").asString()).isEqualTo("waiting");
    assertThat(body.get("aName").asString()).isEqualTo("민수");
    assertThat(body.get("bName").isNull()).isTrue();
    assertThat(body.get("error").isNull()).isTrue();
    assertThat(body.get("result").isNull()).isTrue();
    // 테스트에는 키가 없어 예시 결과 모드다 (개발 규칙 8).
    assertThat(body.get("mock").asBoolean()).isTrue();
  }

  @Test
  @DisplayName("만드는 중이면 generating과 B의 별칭")
  void generating() throws Exception {
    JsonNode body = getOk(insert("generating", "지영", null, null));
    assertThat(body.get("state").asString()).isEqualTo("generating");
    assertThat(body.get("bName").asString()).isEqualTo("지영");
    assertThat(body.get("result").isNull()).isTrue();
  }

  @Test
  @DisplayName("정상 결과는 두 사람의 마음과 제안")
  void doneOk() throws Exception {
    JsonNode result = getOk(insert("done", "지영", "ok", null)).get("result");
    assertThat(result.propertyNames()).containsExactly("status", "a", "b", "suggestion");
    assertThat(result.get("status").asString()).isEqualTo("ok");
    assertThat(result.get("a").get("feeling").asString()).isEqualTo("A의 마음");
    assertThat(result.get("b").get("feeling").asString()).isEqualTo("B의 마음");
    assertThat(result.get("suggestion").asString()).isEqualTo("제안");
  }

  @Test
  @DisplayName("글 부족이면 status만 있고 나머지는 null")
  void doneInsufficient() throws Exception {
    JsonNode result = getOk(insert("done", "지영", "insufficient", null)).get("result");
    assertThat(result.get("status").asString()).isEqualTo("insufficient");
    assertThat(result.get("a").isNull()).isTrue();
    assertThat(result.get("b").isNull()).isTrue();
    assertThat(result.get("suggestion").isNull()).isTrue();
  }

  @Test
  @DisplayName("일시적인 오류는 S-07의 첫 문장")
  void errorTemporary() throws Exception {
    JsonNode body = getOk(insert("error", "지영", null, "temporary"));
    assertThat(body.get("error").asString()).isEqualTo(SessionResponse.TEMPORARY);
    assertThat(body.get("result").isNull()).isTrue();
  }

  @Test
  @DisplayName("상한·계정 한도 오류는 S-07의 둘째 문장")
  void errorCapacity() throws Exception {
    assertThat(getOk(insert("error", "지영", null, "capacity")).get("error").asString())
        .isEqualTo(SessionResponse.CAPACITY);
  }

  @Test
  @DisplayName("어떤 상태에서도 응답에 글, 한 줄, 관계가 없다 (R-20, R-21, R-24)")
  void noPrivateFields() throws Exception {
    for (var state : new String[] {"waiting", "generating", "done", "error"}) {
      String id =
          insert(
              state,
              "waiting".equals(state) ? null : "지영",
              "done".equals(state) ? "ok" : null,
              "error".equals(state) ? "temporary" : null);
      jdbc.sql(
              "INSERT INTO feedback (session_id, who, answer, note, created_at) VALUES (:id, 'a', 'no', :note, :now)")
          .param("id", id)
          .param("note", NOTE)
          .param("now", Timestamp.from(NOW))
          .update();
      String raw = get(id).body();
      assertThat(raw).doesNotContain(A_TEXT, B_TEXT, NOTE, "couple", "relation", "text", "note");
    }
  }

  @Test
  @DisplayName("없는 세션은 404와 S-08 문장")
  void notFound() throws Exception {
    var res = get("nothing-here-123");
    assertThat(res.statusCode()).isEqualTo(404);
    assertThat(res.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertThat(json.readTree(res.body()).get("detail").asString())
        .isEqualTo(SessionService.NOT_FOUND);
  }

  @Test
  @DisplayName("링크 기한이 지난 세션은 DB에 남아 있어도 404 (R-44, R-48)")
  void expired() throws Exception {
    String id = insert("done", "지영", "ok", null, NOW);
    var res = get(id);
    assertThat(res.statusCode()).isEqualTo(404);
    assertThat(json.readTree(res.body()).get("detail").asString())
        .isEqualTo(SessionService.NOT_FOUND);
  }

  @Test
  @DisplayName("B를 기다리다 기한(3일)이 지난 세션도 404 (R-40, R-44)")
  void expiredWaiting() throws Exception {
    assertThat(get(insert("waiting", null, null, null, NOW)).statusCode()).isEqualTo(404);
  }

  @Test
  @DisplayName("링크 기한 바로 전이면 보인다")
  void justBeforeExpiry() throws Exception {
    assertThat(get(insert("done", "지영", "ok", null, NOW.plusMillis(1))).statusCode())
        .isEqualTo(200);
  }

  @Test
  @DisplayName("A-01로 만든 세션을 바로 읽으면 waiting과 A의 별칭")
  void afterCreate() throws Exception {
    var req =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/sessions"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"text\":\"글\"}"))
            .build();
    String id =
        json.readTree(http.send(req, HttpResponse.BodyHandlers.ofString()).body())
            .get("id")
            .asString();
    JsonNode body = getOk(id);
    assertThat(body.get("state").asString()).isEqualTo("waiting");
    assertThat(body.get("aName").asString()).isEqualTo("A");
  }

  private String insert(String state, String bName, String resultStatus, String errorCode) {
    return insert(state, bName, resultStatus, errorCode, NOW.plus(Duration.ofDays(7)));
  }

  private String insert(
      String state, String bName, String resultStatus, String errorCode, Instant viewUntil) {
    String id = UUID.randomUUID().toString().substring(0, 16);
    boolean ok = "ok".equals(resultStatus);
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, relation, b_name, b_text, result_status,
                a_feeling, b_feeling, suggestion, error_code, created_at, expires_at, view_until)
            VALUES (:id, :state, '민수', :aText, 'couple', :bName, :bText, :resultStatus,
                :aFeeling, :bFeeling, :suggestion, :errorCode, :now, :expires, :viewUntil)
            """)
        .param("id", id)
        .param("state", state)
        .param("aText", A_TEXT)
        .param("bName", bName)
        .param("bText", bName == null ? null : B_TEXT)
        .param("resultStatus", resultStatus)
        .param("aFeeling", ok ? "A의 마음" : null)
        .param("bFeeling", ok ? "B의 마음" : null)
        .param("suggestion", ok ? "제안" : null)
        .param("errorCode", errorCode)
        .param("now", Timestamp.from(NOW.minus(Duration.ofDays(1))))
        .param("expires", Timestamp.from(NOW.plus(Duration.ofDays(90))))
        .param("viewUntil", Timestamp.from(viewUntil))
        .update();
    return id;
  }

  private JsonNode getOk(String id) throws Exception {
    var res = get(id);
    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(res.headers().firstValue("Cache-Control")).hasValue("no-store");
    return json.readTree(res.body());
  }

  private HttpResponse<String> get(String id) throws IOException, InterruptedException {
    var req =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/sessions/" + id))
            .GET()
            .build();
    return http.send(req, HttpResponse.BodyHandlers.ofString());
  }
}
