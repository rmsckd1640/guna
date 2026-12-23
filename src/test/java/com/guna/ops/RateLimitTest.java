package com.guna.ops;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.RecordingAnswerJobs;
import com.guna.TestcontainersConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "guna.rate-limit.requests=3")
class RateLimitTest {

  @LocalServerPort int port;
  @Autowired JdbcClient jdbc;

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  @DisplayName("보내는 요청을 합쳐 정한 횟수를 넘으면 429와 Retry-After를 주고, 접속 기록에 남는다 (R-50)")
  void limits() throws Exception {
    jdbc.sql("DELETE FROM access_logs").update();
    HttpResponse<String> created =
        post("/api/sessions", "{\"name\":\"민수\",\"text\":\"A가 쓴 글입니다\"}");
    String id = created.body().replaceAll(".*\"id\"\\s*:\\s*\"([^\"]+)\".*", "$1");
    // 글이 비어 거절된 요청도 센다.
    assertThat(post("/api/sessions/" + id + "/b", "{\"text\":\"\"}").statusCode()).isEqualTo(400);
    assertThat(post("/api/sessions/" + id + "/b", "{\"text\":\"B가 쓴 글입니다\"}").statusCode())
        .isEqualTo(200);

    HttpResponse<String> blocked = post("/api/sessions/" + id + "/feedback", "{}");

    assertThat(blocked.statusCode()).isEqualTo(429);
    // 시계가 멈춰 있으므로 첫 요청이 빠지기까지 1분이 남는다.
    assertThat(blocked.headers().firstValue("retry-after")).contains("60");
    assertThat(blocked.headers().firstValue("content-type")).contains("application/problem+json");
    assertThat(blocked.headers().firstValue("cache-control")).contains("no-store");
    assertThat(blocked.body()).contains("\"status\":429", "\"detail\":\"" + RateLimitFilter.DETAIL);
    assertThat(post("/api/sessions", "{\"name\":\"민수\",\"text\":\"A가 쓴 글입니다\"}").statusCode())
        .isEqualTo(429);
    assertThat(post("/api/opinions", "{\"text\":\"의견입니다\"}").statusCode()).isEqualTo(429);

    // 상태 조회와 화면은 세지 않는다.
    assertThat(get("/api/sessions/" + id).statusCode()).isEqualTo(200);
    assertThat(get("/s/" + id).statusCode()).isEqualTo(200);
    assertThat(get("/api/health").statusCode()).isEqualTo(200);

    assertThat(
            jdbc.sql("SELECT method || ' ' || path || ' ' || status FROM access_logs ORDER BY id")
                .query(String.class)
                .list())
        .containsExactly(
            "POST /api/sessions 201",
            "POST /api/sessions/{id}/b 400",
            "POST /api/sessions/{id}/b 200",
            "POST /api/sessions/{id}/feedback 429",
            "POST /api/sessions 429",
            "POST /api/opinions 429",
            "GET /s/{id} 200");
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

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return http.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
