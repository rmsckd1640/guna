package com.guna.opinion;

import static com.guna.FixedClockConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.RecordingAnswerJobs;
import com.guna.TestcontainersConfiguration;
import com.guna.common.ApiException;
import com.guna.session.InputRules;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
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
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "guna.rate-limit.requests=100")
class OpinionTest {

  private static final String TEXT = "결과를 저장할 수 있으면 좋겠어요";

  @LocalServerPort int port;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper json;

  private final HttpClient http = HttpClient.newHttpClient();

  @BeforeEach
  void clean() {
    jdbc.sql("DELETE FROM opinions").update();
    jdbc.sql("DELETE FROM access_logs").update();
  }

  @Test
  @DisplayName("의견은 앞뒤 공백을 빼고 보낸 시각과 함께 저장하고, 응답에는 넣지 않는다 (R-08)")
  void saves() throws Exception {
    var res = send(Map.of("text", "  " + TEXT + "\n"));

    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(json.readTree(res.body()).propertyNames()).containsExactly("ok");
    assertThat(json.readTree(res.body()).get("ok").asBoolean()).isTrue();
    Map<String, Object> row = jdbc.sql("SELECT * FROM opinions").query().singleRow();
    // 세션 번호나 IP처럼 보낸 사람을 가리키는 칸이 없다.
    assertThat(row).containsOnlyKeys("id", "text", "created_at").containsEntry("text", TEXT);
    assertThat(row.get("created_at")).isEqualTo(Timestamp.from(NOW));
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "{\"text\":null}", "{\"text\":\"\"}", "{\"text\":\" \\n \"}"})
  @DisplayName("의견이 비어 있으면 400과 안내를 주고 저장하지 않는다")
  void empty(String body) throws Exception {
    var res = post(body);

    assertThat(res.statusCode()).isEqualTo(400);
    assertThat(json.readTree(res.body()).get("detail").asString()).isEqualTo(InputRules.EMPTY_TEXT);
    assertThat(texts()).isEmpty();
  }

  @Test
  @DisplayName("의견은 500자까지 받고, 넘으면 400이다 (R-08)")
  void length() throws Exception {
    assertThat(send(Map.of("text", "가".repeat(500))).statusCode()).isEqualTo(200);
    var res = send(Map.of("text", "나".repeat(501)));

    assertThat(res.statusCode()).isEqualTo(400);
    assertThat(json.readTree(res.body()).get("detail").asString())
        .isEqualTo(ApiException.DEFAULT_DETAIL);
    assertThat(texts()).containsExactly("가".repeat(500));
  }

  @Test
  @DisplayName("의견 보내기도 접속 기록에 남는다 (R-43)")
  void accessLog() throws Exception {
    send(Map.of("text", TEXT));

    assertThat(
            jdbc.sql("SELECT method || ' ' || path || ' ' || status FROM access_logs")
                .query(String.class)
                .list())
        .containsExactly("POST /api/opinions 200");
  }

  private List<String> texts() {
    return jdbc.sql("SELECT text FROM opinions").query(String.class).list();
  }

  private HttpResponse<String> send(Map<String, String> body) throws Exception {
    return post(json.writeValueAsString(body));
  }

  private HttpResponse<String> post(String body) throws Exception {
    return http.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/opinions"))
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofString(body))
            .build(),
        BodyHandlers.ofString());
  }
}
