package com.guna.session;

import static com.guna.FixedClockConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.TestcontainersConfiguration;
import com.guna.interpret.AnswerJobs;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Import({
  TestcontainersConfiguration.class,
  FixedClockConfiguration.class,
  SubmitBTest.RecordingJobs.class
})
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class SubmitBTest {

  private static final String B_TEXT = "B가 쓴 비밀 글";

  /** 답 만들기를 부르지 않고, 불린 세션 번호와 generation만 적어 둔다. */
  @TestConfiguration(proxyBeanMethods = false)
  static class RecordingJobs {
    static final ConcurrentLinkedQueue<String> STARTED = new ConcurrentLinkedQueue<>();

    @Bean
    @Primary
    AnswerJobs recordingJobs() {
      return (id, generation) -> STARTED.add(id + ":" + generation);
    }
  }

  @LocalServerPort int port;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper json;

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  @DisplayName("B의 글을 받으면 generating으로 바꾸고 답 만들기를 한 번 시작한다")
  void submits() throws Exception {
    String id = insert("waiting", "민수", NOW.plus(Duration.ofDays(3)));

    var res = submit(id, "{\"name\":\"  지영 \",\"text\":\"  " + B_TEXT + " \"}");

    assertThat(res.statusCode()).isEqualTo(200);
    JsonNode body = json.readTree(res.body());
    assertThat(body.propertyNames())
        .containsExactly("id", "state", "aName", "bName", "error", "result");
    assertThat(body.get("state").asString()).isEqualTo("generating");
    assertThat(body.get("aName").asString()).isEqualTo("민수");
    assertThat(body.get("bName").asString()).isEqualTo("지영");
    assertThat(res.body()).doesNotContain(B_TEXT, "A의 글");

    Map<String, Object> row = row(id);
    assertThat(row)
        .containsEntry("state", "generating")
        .containsEntry("b_name", "지영")
        .containsEntry("b_text", B_TEXT)
        .containsEntry("generation", 1);
    assertThat(instant(row.get("b_submitted_at"))).isEqualTo(NOW);
    assertThat(instant(row.get("generating_since"))).isEqualTo(NOW);
    assertThat(started(id)).containsExactly(id + ":1");
  }

  @Test
  @DisplayName("링크는 B가 낸 때부터 7일 열리고, 데이터는 만든 때부터 90일 뒤 지운다 (R-41, R-48)")
  void deadlines() throws Exception {
    String id = insert("waiting", "민수", NOW.plus(Duration.ofDays(1)));
    assertThat(submit(id, "{\"text\":\"글\"}").statusCode()).isEqualTo(200);

    Map<String, Object> row = row(id);
    assertThat(instant(row.get("view_until"))).isEqualTo(NOW.plus(Duration.ofDays(7)));
    assertThat(instant(row.get("expires_at")))
        .isEqualTo(instant(row.get("created_at")).plus(Duration.ofDays(90)));
  }

  @Test
  @DisplayName("동시에 여러 번 보내도 하나만 받고 나머지는 409, 답 만들기는 한 번만 시작한다 (R-10)")
  void concurrent() throws Exception {
    String id = insert("waiting", "민수", NOW.plus(Duration.ofDays(3)));

    List<CompletableFuture<HttpResponse<String>>> sent =
        IntStream.range(0, 8)
            .mapToObj(i ->
                http.sendAsync(request(id, "{\"text\":\"글 " + i + "\"}"), BodyHandlers.ofString()))
            .toList();
    List<Integer> statuses = sent.stream().map(f -> f.join().statusCode()).toList();

    assertThat(statuses).containsOnly(200, 409).filteredOn(s -> s == 200).hasSize(1);
    assertThat(started(id)).containsExactly(id + ":1");
    assertThat(row(id)).containsEntry("generation", 1);
  }

  @Test
  @DisplayName("이미 B가 쓴 세션이면 409와 1.7의 문장")
  void alreadySubmitted() throws Exception {
    for (String state : new String[] {"generating", "done", "error"}) {
      String id = insert(state, "민수", NOW.plus(Duration.ofDays(7)));
      var res = submit(id, "{\"text\":\"글\"}");
      assertThat(res.statusCode()).isEqualTo(409);
      assertThat(detail(res)).isEqualTo(SessionService.ALREADY_SUBMITTED);
      assertThat(started(id)).isEmpty();
    }
  }

  @Test
  @DisplayName("글과 별칭 오류는 409보다 먼저 나온다")
  void inputBeforeConflict() throws Exception {
    String id = insert("generating", "민수", NOW.plus(Duration.ofDays(7)));

    var empty = submit(id, "{\"text\":\"   \"}");
    assertThat(empty.statusCode()).isEqualTo(400);
    assertThat(detail(empty)).isEqualTo(InputRules.EMPTY_TEXT);

    var sameName = submit(id, "{\"name\":\"민수\",\"text\":\"글\"}");
    assertThat(sameName.statusCode()).isEqualTo(400);
    assertThat(detail(sameName)).isEqualTo(InputRules.NAME_TAKEN);
  }

  @Test
  @DisplayName("A가 별칭을 B로 적고 B가 비우면 별칭이 같다고 알린다 (R-04)")
  void defaultNameTaken() throws Exception {
    String id = insert("waiting", "B", NOW.plus(Duration.ofDays(3)));
    var res = submit(id, "{\"text\":\"글\"}");
    assertThat(res.statusCode()).isEqualTo(400);
    assertThat(detail(res)).isEqualTo(InputRules.NAME_TAKEN);
  }

  @Test
  @DisplayName("입력 오류면 세션은 그대로 waiting이고 답 만들기를 시작하지 않는다")
  void badInputKeepsWaiting() throws Exception {
    String id = insert("waiting", "민수", NOW.plus(Duration.ofDays(3)));
    assertThat(submit(id, "{\"text\":\"\"}").statusCode()).isEqualTo(400);
    assertThat(row(id)).containsEntry("state", "waiting").containsEntry("generation", 0);
    assertThat(row(id).get("b_text")).isNull();
    assertThat(started(id)).isEmpty();
  }

  @Test
  @DisplayName("B의 별칭을 비우면 B로 저장한다 (R-03)")
  void defaultName() throws Exception {
    String id = insert("waiting", "민수", NOW.plus(Duration.ofDays(3)));
    assertThat(submit(id, "{\"text\":\"글\"}").statusCode()).isEqualTo(200);
    assertThat(row(id)).containsEntry("b_name", "B");
  }

  @Test
  @DisplayName("없는 세션과 기한이 지난 세션은 글이 틀려도 404가 먼저다 (R-44)")
  void notFound() throws Exception {
    var missing = submit("nothing-here-123", "{\"text\":\"\"}");
    assertThat(missing.statusCode()).isEqualTo(404);
    assertThat(detail(missing)).isEqualTo(SessionService.NOT_FOUND);

    String expired = insert("waiting", "민수", NOW);
    var res = submit(expired, "{\"text\":\"\"}");
    assertThat(res.statusCode()).isEqualTo(404);
    assertThat(row(expired)).containsEntry("state", "waiting");
    assertThat(started(expired)).isEmpty();
  }

  private String insert(String state, String aName, Instant viewUntil) {
    String id = UUID.randomUUID().toString().substring(0, 16);
    boolean hasB = !"waiting".equals(state);
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, b_name, b_text, result_status,
                generation, created_at, expires_at, view_until)
            VALUES (:id, :state, :aName, 'A의 글', :bName, :bText, :resultStatus,
                :generation, :created, :expires, :viewUntil)
            """)
        .param("id", id)
        .param("state", state)
        .param("aName", aName)
        .param("bName", hasB ? "지영" : null)
        .param("bText", hasB ? "먼저 쓴 B의 글" : null)
        .param("resultStatus", "done".equals(state) ? "insufficient" : null)
        .param("generation", hasB ? 1 : 0)
        .param("created", Timestamp.from(NOW.minus(Duration.ofDays(1))))
        .param("expires", Timestamp.from(NOW.plus(Duration.ofDays(2))))
        .param("viewUntil", Timestamp.from(viewUntil))
        .update();
    return id;
  }

  private List<String> started(String id) {
    return RecordingJobs.STARTED.stream().filter(s -> s.startsWith(id + ":")).toList();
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

  private HttpRequest request(String id, String body) {
    return HttpRequest.newBuilder(
            URI.create("http://localhost:" + port + "/api/sessions/" + id + "/b"))
        .header("Content-Type", "application/json")
        .POST(BodyPublishers.ofString(body))
        .build();
  }

  private HttpResponse<String> submit(String id, String body) throws Exception {
    return http.send(request(id, body), BodyHandlers.ofString());
  }
}
