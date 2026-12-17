package com.guna.session;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.TestcontainersConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

@Import({TestcontainersConfiguration.class, CreateSessionTest.FixedClock.class})
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class CreateSessionTest {

  static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

  @TestConfiguration(proxyBeanMethods = false)
  static class FixedClock {
    @Bean
    @Primary
    Clock fixedClock() {
      return Clock.fixed(NOW, ZoneOffset.UTC);
    }
  }

  @LocalServerPort int port;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper json;

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  @DisplayName("A의 글을 보내면 다듬어서 waiting으로 저장하고 201과 번호만 준다")
  void creates() throws Exception {
    var res = post("{\"name\":\"  민수 \",\"text\":\"  어제 싸웠어요 \",\"relation\":\"couple\"}");

    assertThat(res.statusCode()).isEqualTo(201);
    assertThat(res.headers().firstValue("Content-Type")).hasValue("application/json");
    JsonNode body = json.readTree(res.body());
    assertThat(body.propertyNames()).containsExactly("id");

    Map<String, Object> row = row(body.get("id").asString());
    assertThat(row)
        .containsEntry("state", "waiting")
        .containsEntry("a_name", "민수")
        .containsEntry("a_text", "어제 싸웠어요")
        .containsEntry("relation", "couple")
        .containsEntry("generation", 0);
    assertThat(row.get("b_name")).isNull();
    assertThat(row.get("b_text")).isNull();
    assertThat(row.get("generating_since")).isNull();
  }

  @Test
  @DisplayName("만든 때는 Clock에서, 삭제 기한과 링크 기한은 3일 뒤다 (R-40)")
  void times() throws Exception {
    var row = row(createdId("{\"text\":\"글\"}"));
    assertThat(instant(row.get("created_at"))).isEqualTo(NOW);
    assertThat(instant(row.get("expires_at"))).isEqualTo(Instant.parse("2026-12-20T03:00:00Z"));
    assertThat(instant(row.get("view_until"))).isEqualTo(Instant.parse("2026-12-20T03:00:00Z"));
  }

  @Test
  @DisplayName("별칭을 비우면 A로 저장한다 (R-03)")
  void defaultName() throws Exception {
    assertThat(row(createdId("{\"text\":\"글\"}"))).containsEntry("a_name", "A");
  }

  @ParameterizedTest
  @ValueSource(strings = {"couple", "family", "friend", "coworker", "other"})
  @DisplayName("정해진 관계 값은 그대로 저장한다 (R-07)")
  void relation(String relation) throws Exception {
    var row = row(createdId("{\"text\":\"글\",\"relation\":\"" + relation + "\"}"));
    assertThat(row).containsEntry("relation", relation);
  }

  @ParameterizedTest
  @ValueSource(strings = {"\"lover\"", "\"Couple\"", "\" couple\"", "\"\"", "null", "3"})
  @DisplayName("정해지지 않은 관계 값은 비운다 (R-07)")
  void unknownRelation(String relation) throws Exception {
    var row = row(createdId("{\"text\":\"글\",\"relation\":" + relation + "}"));
    assertThat(row.get("relation")).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"[\"couple\"]", "{\"v\":\"couple\"}", "true"})
  @DisplayName("관계 자리에 문자열이 아닌 값이 와도 글은 받고 관계는 비운다 (R-07)")
  void relationNotString(String relation) throws Exception {
    var row = row(createdId("{\"text\":\"글\",\"relation\":" + relation + "}"));
    assertThat(row.get("relation")).isNull();
  }

  @Test
  @DisplayName("관계 칸이 없어도 만든다")
  void noRelation() throws Exception {
    assertThat(row(createdId("{\"text\":\"글\"}")).get("relation")).isNull();
  }

  @Test
  @DisplayName("빈 글이면 400이고 저장하지 않는다")
  void emptyText() throws Exception {
    int before = count();
    var res = post("{\"text\":\"   \",\"name\":\"민수\"}");
    assertThat(res.statusCode()).isEqualTo(400);
    assertThat(json.readTree(res.body()).get("detail").asString()).isEqualTo(InputRules.EMPTY_TEXT);
    assertThat(count()).isEqualTo(before);
  }

  @Test
  @DisplayName("번호는 URL에 그대로 쓸 수 있는 16자이고 매번 다르다")
  void ids() throws Exception {
    Set<String> ids = new HashSet<>();
    for (int i = 0; i < 20; i++) {
      ids.add(createdId("{\"text\":\"글\"}"));
    }
    assertThat(ids).hasSize(20).allMatch(id -> id.matches("[A-Za-z0-9_-]{16}"));
  }

  private String createdId(String body) throws Exception {
    var res = post(body);
    assertThat(res.statusCode()).isEqualTo(201);
    return json.readTree(res.body()).get("id").asString();
  }

  private Map<String, Object> row(String id) {
    return jdbc.sql("SELECT * FROM sessions WHERE id = :id").param("id", id).query().singleRow();
  }

  private int count() {
    return jdbc.sql("SELECT count(*) FROM sessions").query(Integer.class).single();
  }

  private static Instant instant(Object value) {
    return switch (value) {
      case java.sql.Timestamp t -> t.toInstant();
      case OffsetDateTime o -> o.toInstant();
      default -> throw new IllegalArgumentException(value.getClass().getName());
    };
  }

  private HttpResponse<String> post(String body) throws IOException, InterruptedException {
    var req =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/sessions"))
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofString(body))
            .build();
    return http.send(req, HttpResponse.BodyHandlers.ofString());
  }
}
