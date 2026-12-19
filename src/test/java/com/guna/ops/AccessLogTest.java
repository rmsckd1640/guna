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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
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
class AccessLogTest {

  @LocalServerPort int port;
  @Autowired JdbcClient jdbc;

  private final HttpClient http = HttpClient.newHttpClient();

  @BeforeEach
  void clear() {
    jdbc.sql("DELETE FROM access_logs").update();
  }

  @Test
  @DisplayName("보내는 요청은 응답 코드와 함께 남고, 주소의 세션 번호는 {id}로 바뀐다 (R-43, R-47)")
  void writes() throws Exception {
    HttpResponse<String> created =
        post("/api/sessions", "{\"name\":\"민수\",\"text\":\"A가 쓴 글입니다\"}");
    String id = created.body().replaceAll(".*\"id\"\\s*:\\s*\"([^\"]+)\".*", "$1");
    post("/api/sessions/" + id + "/b", "{\"text\":\"B가 쓴 글입니다\"}");
    post("/api/sessions/" + id + "/retry", "{}");
    post("/api/sessions/" + id + "/feedback", "{\"who\":\"a\",\"answer\":\"yes\"}");

    List<Map<String, Object>> rows = rows();
    assertThat(rows)
        .extracting(r -> r.get("method") + " " + r.get("path") + " " + r.get("status"))
        .containsExactly(
            "POST /api/sessions 201",
            "POST /api/sessions/{id}/b 200",
            "POST /api/sessions/{id}/retry 409",
            "POST /api/sessions/{id}/feedback 409");
    assertThat(rows)
        .allSatisfy(r -> {
          assertThat(r.get("ip")).isEqualTo("127.0.0.1");
          assertThat(r.get("created_at")).isEqualTo(Timestamp.from(NOW));
        });
    // 세션 번호는 어느 칸에도 없다 (R-47).
    assertThat(rows.toString()).doesNotContain(id);
  }

  @Test
  @DisplayName("화면 첫 접속은 남기고, 상태 조회·health·파일은 남기지 않는다 (설계서 3.4)")
  void screens() throws Exception {
    get("/");
    get("/privacy");
    get("/s/abcdefgh12345678");
    get("/api/sessions/abcdefgh12345678");
    get("/api/health");
    get("/robots.txt");

    assertThat(rows())
        .extracting(r -> r.get("method") + " " + r.get("path") + " " + r.get("status"))
        .containsExactly("GET / 200", "GET /privacy 200", "GET /s/{id} 200");
    assertThat(rows().toString()).doesNotContain("abcdefgh12345678");
  }

  @Test
  @DisplayName("본문이 너무 커서 막힌 요청도 413으로 남는다")
  void tooLarge() throws Exception {
    String big = "{\"name\":\"민수\",\"text\":\"" + "가".repeat(40_000) + "\"}";
    assertThat(post("/api/sessions", big).statusCode()).isEqualTo(413);

    assertThat(rows())
        .extracting(r -> r.get("path") + " " + r.get("status"))
        .containsExactly("/api/sessions 413");
  }

  @Test
  @DisplayName("기록이 늦게 들어가도, 응답을 받았을 때는 이미 남아 있다")
  void beforeResponse() throws Exception {
    // DB가 기록 한 줄을 넣는 데 0.3초 걸리게 한다. 응답이 기록보다 먼저 나가면 아래 읽기에서 줄이 빠진다.
    jdbc.sql(
            """
            CREATE FUNCTION slow_access_log() RETURNS trigger AS $$
            BEGIN PERFORM pg_sleep(0.3); RETURN NEW; END $$ LANGUAGE plpgsql
            """)
        .update();
    jdbc.sql(
            """
            CREATE TRIGGER slow_access_log BEFORE INSERT ON access_logs
            FOR EACH ROW EXECUTE FUNCTION slow_access_log()
            """)
        .update();
    try {
      post("/api/sessions", "{\"name\":\"민수\",\"text\":\"A가 쓴 글입니다\"}");
      assertThat(rows()).hasSize(1);
      post("/api/sessions", "{\"name\":\"민수\",\"text\":\"" + "가".repeat(40_000) + "\"}");
      assertThat(rows()).hasSize(2);
      get("/");
      assertThat(rows())
          .extracting(r -> r.get("method") + " " + r.get("path") + " " + r.get("status"))
          .containsExactly("POST /api/sessions 201", "POST /api/sessions 413", "GET / 200");
    } finally {
      jdbc.sql("DROP TRIGGER slow_access_log ON access_logs").update();
      jdbc.sql("DROP FUNCTION slow_access_log()").update();
    }
  }

  @Test
  @DisplayName("주소에 ';' 값을 붙이거나 글자를 %xx로 바꿔 써도 같은 요청으로 남는다")
  void oddPaths() throws Exception {
    String body = "{\"name\":\"민수\",\"text\":\"A가 쓴 글입니다\"}";
    assertThat(post("/api/sessions;a=1", body).statusCode()).isEqualTo(201);
    assertThat(post("/api/session%73", body).statusCode()).isEqualTo(201);
    get("/s/abcdefgh12345678;x=1");

    assertThat(rows())
        .extracting(r -> r.get("method") + " " + r.get("path") + " " + r.get("status"))
        .containsExactly("POST /api/sessions 201", "POST /api/sessions 201", "GET /s/{id} 200");
  }

  @Test
  @DisplayName("남길 요청과 저장할 주소를 고른다")
  void saved() {
    assertThat(Routes.saved("GET", "/s/abc/")).isEqualTo("/s/{id}");
    assertThat(Routes.saved("POST", "/api/sessions/abc/b")).isEqualTo("/api/sessions/{id}/b");
    assertThat(Routes.saved("GET", "/api/sessions/abc")).isNull();
    assertThat(Routes.saved("POST", "/api/sessions/abc/other")).isNull();
    assertThat(Routes.saved("GET", "/other-screen")).isNull();
    assertThat(Routes.saved("POST", "/")).isNull();
  }

  private List<Map<String, Object>> rows() {
    return jdbc.sql("SELECT ip, method, path, status, created_at FROM access_logs ORDER BY id")
        .query()
        .listOfRows();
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

  private void get(String path) throws IOException, InterruptedException {
    http.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
        HttpResponse.BodyHandlers.discarding());
  }
}
