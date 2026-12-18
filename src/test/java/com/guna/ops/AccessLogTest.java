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

    List<Map<String, Object>> rows = rows(4);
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

    assertThat(rows(3))
        .extracting(r -> r.get("method") + " " + r.get("path") + " " + r.get("status"))
        .containsExactly("GET / 200", "GET /privacy 200", "GET /s/{id} 200");
    assertThat(rows().toString()).doesNotContain("abcdefgh12345678");
  }

  @Test
  @DisplayName("본문이 너무 커서 막힌 요청도 413으로 남는다")
  void tooLarge() throws Exception {
    String big = "{\"name\":\"민수\",\"text\":\"" + "가".repeat(40_000) + "\"}";
    assertThat(post("/api/sessions", big).statusCode()).isEqualTo(413);

    assertThat(rows(1))
        .extracting(r -> r.get("path") + " " + r.get("status"))
        .containsExactly("/api/sessions 413");
  }

  @Test
  @DisplayName("주소에 ';' 값을 붙이거나 글자를 %xx로 바꿔 써도 같은 요청으로 남는다")
  void oddPaths() throws Exception {
    String body = "{\"name\":\"민수\",\"text\":\"A가 쓴 글입니다\"}";
    assertThat(post("/api/sessions;a=1", body).statusCode()).isEqualTo(201);
    assertThat(post("/api/session%73", body).statusCode()).isEqualTo(201);
    get("/s/abcdefgh12345678;x=1");

    assertThat(rows(3))
        .extracting(r -> r.get("method") + " " + r.get("path") + " " + r.get("status"))
        .containsExactly("POST /api/sessions 201", "POST /api/sessions 201", "GET /s/{id} 200");
  }

  @Test
  @DisplayName("화면은 길이를 정해 먼저 내보내고, API 응답은 나뉘어 가지 않는다")
  void flushOnlyScreens() throws Exception {
    HttpResponse<Void> screen =
        http.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/s/abcdefgh12345678"))
                .build(),
            HttpResponse.BodyHandlers.discarding());
    HttpResponse<String> api = post("/api/sessions", "{\"name\":\"민수\",\"text\":\"A가 쓴 글입니다\"}");

    assertThat(screen.headers().firstValue("content-length")).isPresent();
    assertThat(api.headers().firstValue("transfer-encoding")).isEmpty();
    assertThat(api.headers().firstValue("content-length")).isPresent();
  }

  @Test
  @DisplayName("남길 요청과 저장할 주소를 고른다")
  void saved() {
    assertThat(AccessLogFilter.saved("GET", "/s/abc/")).isEqualTo("/s/{id}");
    assertThat(AccessLogFilter.saved("POST", "/api/sessions/abc/b"))
        .isEqualTo("/api/sessions/{id}/b");
    assertThat(AccessLogFilter.saved("GET", "/api/sessions/abc")).isNull();
    assertThat(AccessLogFilter.saved("POST", "/api/sessions/abc/other")).isNull();
    assertThat(AccessLogFilter.saved("GET", "/other-screen")).isNull();
    assertThat(AccessLogFilter.saved("POST", "/")).isNull();
  }

  /** 기록이 {@code expected}줄이 될 때까지 잠깐 기다린다. 화면은 응답을 먼저 내보낸 뒤 기록하므로, 응답을 받은 때 아직 기록 전일 수 있다. */
  private List<Map<String, Object>> rows(int expected) throws InterruptedException {
    long until = System.nanoTime() + Duration.ofSeconds(5).toNanos();
    List<Map<String, Object>> rows = rows();
    while (rows.size() < expected && System.nanoTime() < until) {
      Thread.sleep(20);
      rows = rows();
    }
    return rows;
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
