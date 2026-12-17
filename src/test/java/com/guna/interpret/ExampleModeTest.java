package com.guna.interpret;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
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

/** 키가 없는 local에서 글을 내면 예시 결과가 나온다 (설계서 9). 테스트에는 늘 키가 없다 (build.gradle.kts). */
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "guna.answer.example-delay=300ms")
class ExampleModeTest {

  @LocalServerPort int port;
  @Autowired JdbcClient jdbc;

  private final HttpClient http = HttpClient.newHttpClient();
  private final JsonMapper json = new JsonMapper();

  @Test
  @DisplayName("기다리는 동안은 만드는 중이고, 그 뒤 두 이름이 든 예시 결과와 mock이 나온다")
  void exampleResult() throws Exception {
    String id = create("민준", "약속에 늦어서 많이 서운했어요");
    JsonNode submitted = submitB(id, "지수", "일이 늦게 끝나서 어쩔 수 없었어요");

    // 제출 응답은 상태를 바꾼 직후에 만들어지므로 지연과 상관없이 만드는 중이다.
    assertThat(submitted.get("state").asString()).isEqualTo("generating");
    JsonNode done = waitUntilDone(id);

    assertThat(done.get("mock").asBoolean()).isTrue();
    JsonNode result = done.get("result");
    assertThat(result.get("status").asString()).isEqualTo("ok");
    assertThat(result.get("a").get("feeling").asString()).startsWith("(예시 결과) 민준이 ");
    assertThat(result.get("suggestion").asString()).startsWith("민준과 지수 두 사람");
    // 실제로 부른 것이 아니므로 호출 기록을 남기지 않는다 (설계서 3.3).
    assertThat(
            jdbc.sql("SELECT count(*) FROM llm_calls WHERE session_id = :id")
                .param("id", id)
                .query(Integer.class)
                .single())
        .isZero();
  }

  @Test
  @DisplayName("짧은 글은 실제 호출과 같이 글 부족이 된다 (R-67)")
  void shortText() throws Exception {
    String id = create("민준", "약속에 늦어서 많이 서운했어요");
    submitB(id, "지수", "몰라 미안");

    JsonNode done = waitUntilDone(id);

    assertThat(done.get("result").get("status").asString()).isEqualTo("insufficient");
  }

  private String create(String name, String text) throws Exception {
    String body = json.writeValueAsString(java.util.Map.of("name", name, "text", text));
    var res = http.send(post("/api/sessions", body), BodyHandlers.ofString());
    assertThat(res.statusCode()).isEqualTo(201);
    return json.readTree(res.body()).get("id").asString();
  }

  private JsonNode submitB(String id, String name, String text) throws Exception {
    String body = json.writeValueAsString(java.util.Map.of("name", name, "text", text));
    var res = http.send(post("/api/sessions/" + id + "/b", body), BodyHandlers.ofString());
    assertThat(res.statusCode()).isEqualTo(200);
    return json.readTree(res.body());
  }

  private JsonNode waitUntilDone(String id) throws Exception {
    long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
    JsonNode body = get(id);
    while (!"done".equals(body.get("state").asString()) && System.nanoTime() < deadline) {
      Thread.sleep(50);
      body = get(id);
    }
    assertThat(body.get("state").asString()).isEqualTo("done");
    return body;
  }

  private JsonNode get(String id) throws Exception {
    var req = HttpRequest.newBuilder(URI.create(base() + "/api/sessions/" + id)).GET().build();
    return json.readTree(http.send(req, BodyHandlers.ofString()).body());
  }

  private HttpRequest post(String path, String body) {
    return HttpRequest.newBuilder(URI.create(base() + path))
        .header("Content-Type", "application/json")
        .POST(BodyPublishers.ofString(body))
        .build();
  }

  private String base() {
    return "http://localhost:" + port;
  }
}
