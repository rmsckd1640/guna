package com.guna.session;

import static com.guna.FixedClockConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.RecordingAnswerJobs;
import com.guna.TestcontainersConfiguration;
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
import java.util.stream.IntStream;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Import({
  TestcontainersConfiguration.class,
  FixedClockConfiguration.class,
  RecordingAnswerJobs.class
})
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class RetryTest {

  private static final Instant VIEW_UNTIL = NOW.plus(Duration.ofDays(5));

  @LocalServerPort int port;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper json;

  private final HttpClient http = HttpClient.newHttpClient();

  @ParameterizedTest
  @ValueSource(strings = {"temporary", "capacity"})
  @DisplayName("오류 상태면 generating으로 바꾸고 답 만들기를 다시 시작한다 (R-11)")
  void retries(String errorCode) throws Exception {
    String id = insert("error", errorCode, VIEW_UNTIL);

    var res = retry(id);

    assertThat(res.statusCode()).isEqualTo(200);
    JsonNode body = json.readTree(res.body());
    assertThat(body.propertyNames())
        // 테스트에는 키가 없어 예시 결과 모드라 mock이 붙는다 (개발 규칙 8).
        .containsExactly("id", "state", "aName", "bName", "error", "result", "mock");
    assertThat(body.get("state").asString()).isEqualTo("generating");
    assertThat(body.get("error").isNull()).isTrue();
    assertThat(res.body()).doesNotContain("A의 글", "B의 글");

    Map<String, Object> row = row(id);
    assertThat(row).containsEntry("state", "generating").containsEntry("generation", 2);
    assertThat(row.get("error_code")).isNull();
    assertThat(instant(row.get("generating_since"))).isEqualTo(NOW);
    assertThat(RecordingAnswerJobs.started(id)).containsExactly(id + ":2");
  }

  @Test
  @DisplayName("다시 시도해도 링크 기한은 늘지 않는다 (R-48, D-13)")
  void keepsDeadline() throws Exception {
    String id = insert("error", "temporary", VIEW_UNTIL);
    assertThat(retry(id).statusCode()).isEqualTo(200);
    assertThat(instant(row(id).get("view_until"))).isEqualTo(VIEW_UNTIL);
  }

  @ParameterizedTest
  @ValueSource(strings = {"waiting", "generating", "done"})
  @DisplayName("오류 상태가 아니면 409와 1.7의 문장, 세션은 그대로다")
  void notError(String state) throws Exception {
    String id = insert(state, null, VIEW_UNTIL);

    var res = retry(id);

    assertThat(res.statusCode()).isEqualTo(409);
    assertThat(detail(res)).isEqualTo(SessionService.CANNOT_RETRY);
    assertThat(row(id)).containsEntry("state", state);
    assertThat(RecordingAnswerJobs.started(id)).isEmpty();
  }

  @Test
  @DisplayName("동시에 여러 번 눌러도 다시 시작은 한 번이다")
  void concurrent() throws Exception {
    String id = insert("error", "temporary", VIEW_UNTIL);

    List<Integer> statuses =
        IntStream.range(0, 8)
            .mapToObj(i -> http.sendAsync(request(id), BodyHandlers.ofString()))
            .toList()
            .stream()
            .map(f -> f.join().statusCode())
            .toList();

    assertThat(statuses).containsOnly(200, 409).filteredOn(s -> s == 200).hasSize(1);
    assertThat(RecordingAnswerJobs.started(id)).containsExactly(id + ":2");
    assertThat(row(id)).containsEntry("generation", 2).containsEntry("state", "generating");
  }

  @Test
  @DisplayName("없는 세션과 기한이 지난 세션은 404 (R-44, R-48)")
  void notFound() throws Exception {
    var missing = retry("nothing-here-123");
    assertThat(missing.statusCode()).isEqualTo(404);
    assertThat(detail(missing)).isEqualTo(SessionService.NOT_FOUND);

    String expired = insert("error", "temporary", NOW);
    var res = retry(expired);
    assertThat(res.statusCode()).isEqualTo(404);
    assertThat(detail(res)).isEqualTo(SessionService.NOT_FOUND);
    assertThat(row(expired)).containsEntry("state", "error");
    assertThat(RecordingAnswerJobs.started(expired)).isEmpty();
  }

  @Test
  @DisplayName("기한이 지났으면 오류 상태가 아니어도 409가 아니라 404다")
  void notFoundBeforeConflict() throws Exception {
    var res = retry(insert("done", null, NOW));
    assertThat(res.statusCode()).isEqualTo(404);
    assertThat(detail(res)).isEqualTo(SessionService.NOT_FOUND);
  }

  private String insert(String state, String errorCode, Instant viewUntil) {
    String id = UUID.randomUUID().toString().substring(0, 16);
    boolean hasB = !"waiting".equals(state);
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, b_name, b_text, result_status,
                error_code, generation, created_at, expires_at, view_until)
            VALUES (:id, :state, '민수', 'A의 글', :bName, :bText, :resultStatus,
                :errorCode, :generation, :created, :expires, :viewUntil)
            """)
        .param("id", id)
        .param("state", state)
        .param("bName", hasB ? "지영" : null)
        .param("bText", hasB ? "B의 글" : null)
        .param("resultStatus", "done".equals(state) ? "insufficient" : null)
        .param("errorCode", errorCode)
        .param("generation", hasB ? 1 : 0)
        .param("created", Timestamp.from(NOW.minus(Duration.ofDays(3))))
        .param("expires", Timestamp.from(NOW.plus(Duration.ofDays(87))))
        .param("viewUntil", Timestamp.from(viewUntil))
        .update();
    return id;
  }

  private Map<String, Object> row(String id) {
    return jdbc.sql("SELECT * FROM sessions WHERE id = :id").param("id", id).query().singleRow();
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

  // 화면은 본문 없이 보낸다.
  private HttpRequest request(String id) {
    return HttpRequest.newBuilder(
            URI.create("http://localhost:" + port + "/api/sessions/" + id + "/retry"))
        .POST(BodyPublishers.noBody())
        .build();
  }

  private HttpResponse<String> retry(String id) throws Exception {
    return http.send(request(id), BodyHandlers.ofString());
  }
}
