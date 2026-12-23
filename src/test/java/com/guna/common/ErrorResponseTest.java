package com.guna.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.TestcontainersConfiguration;
import com.guna.session.InputRules;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 오류 응답은 필터와 서블릿 컨테이너의 오류 처리를 거치므로 실제 서버에 요청한다.
@Import({TestcontainersConfiguration.class, ErrorResponseTest.Probe.class})
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class ErrorResponseTest {

  private static final int MAX = 64 * 1024;

  @LocalServerPort int port;
  @Autowired JsonMapper json;
  @Autowired InputLimits limits;

  private final HttpClient http = HttpClient.newHttpClient();

  /** 세션 API(T-21~)가 생기기 전에 입력 규칙과 스프링 오류를 HTTP로 시험하는 주소. */
  @RestController
  static class Probe {

    private final InputRules rules;

    Probe(InputRules rules) {
      this.rules = rules;
    }

    record Body(String name, String text) {}

    @PostMapping("/api/probe/a")
    InputRules.Statement a(@RequestBody Body body) {
      return rules.a(body.name(), body.text());
    }

    @GetMapping("/api/probe/number")
    int number(@RequestParam int n) {
      return n;
    }

    @GetMapping("/api/probe/boom")
    void boom() {
      throw new IllegalStateException("사용자 글이 섞인 메시지");
    }

    @GetMapping("/api/probe/send-error")
    void sendError(HttpServletResponse response) throws IOException {
      response.sendError(400);
    }
  }

  @Test
  @DisplayName("설정의 제한 값이 명세서와 같다")
  void limits() {
    assertThat(limits.textMax()).isEqualTo(2000);
    assertThat(limits.nameMax()).isEqualTo(8);
    assertThat(limits.noteMax()).isEqualTo(300);
    assertThat(limits.opinionMax()).isEqualTo(500);
    assertThat(limits.bodyMax()).isEqualTo(DataSize.ofKilobytes(64));
  }

  @Test
  @DisplayName("다듬은 글과 별칭으로 받는다")
  void accepts() throws Exception {
    var res = postJson("/api/probe/a", "{\"name\":\"  민수 \",\"text\":\" 안녕 \"}");
    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(json.readTree(res.body()).get("name").asString()).isEqualTo("민수");
  }

  @Test
  @DisplayName("빈 글은 400과 '내용을 적어주세요.'")
  void emptyText() throws Exception {
    assertProblem(postJson("/api/probe/a", "{\"text\":\"  \"}"), 400, InputRules.EMPTY_TEXT);
  }

  @Test
  @DisplayName("글 칸이 없으면 400과 '내용을 적어주세요.'")
  void missingText() throws Exception {
    assertProblem(postJson("/api/probe/a", "{}"), 400, InputRules.EMPTY_TEXT);
  }

  @Test
  @DisplayName("2,000자를 넘는 글은 400과 '요청을 처리하지 못했어요.'")
  void tooLongText() throws Exception {
    var body = "{\"text\":\"" + "가".repeat(2001) + "\"}";
    assertProblem(postJson("/api/probe/a", body), 400, ApiException.DEFAULT_DETAIL);
  }

  @Test
  @DisplayName("깨진 JSON은 400")
  void brokenJson() throws Exception {
    assertProblem(postJson("/api/probe/a", "{\"text\":"), 400, ApiException.DEFAULT_DETAIL);
  }

  @Test
  @DisplayName("본문이 없으면 400")
  void noBody() throws Exception {
    assertProblem(postJson("/api/probe/a", ""), 400, ApiException.DEFAULT_DETAIL);
  }

  @Test
  @DisplayName("숫자 자리에 글자가 오면 400")
  void typeMismatch() throws Exception {
    assertProblem(get("/api/probe/number?n=abc"), 400, ApiException.DEFAULT_DETAIL);
  }

  @Test
  @DisplayName("JSON이 아닌 본문은 415이고 Accept 헤더가 남는다")
  void unsupportedMediaType() throws Exception {
    var req =
        request("/api/probe/a")
            .header("Content-Type", "text/plain")
            .POST(BodyPublishers.ofString("안녕"))
            .build();
    var res = send(req);
    assertProblem(res, 415, ApiException.DEFAULT_DETAIL);
    assertThat(res.headers().firstValue("Accept"))
        .hasValueSatisfying(v -> assertThat(v).contains("application/json"));
  }

  @Test
  @DisplayName("허용하지 않는 방식은 405이고 Allow 헤더가 남는다")
  void methodNotAllowed() throws Exception {
    var res = postJson("/api/health", "{}");
    assertProblem(res, 405, ApiException.DEFAULT_DETAIL);
    assertThat(res.headers().firstValue("Allow"))
        .hasValueSatisfying(v -> assertThat(v).contains("GET"));
  }

  @Test
  @DisplayName("알 수 없는 API 주소는 404")
  void notFound() throws Exception {
    assertProblem(get("/api/nothing"), 404, ApiException.DEFAULT_DETAIL);
  }

  @Test
  @DisplayName("예상하지 못한 오류는 500과 서버 오류 문구, 예외 메시지는 내보내지 않는다")
  void unexpected() throws Exception {
    var res = get("/api/probe/boom");
    assertProblem(res, 500, ApiException.SERVER_DETAIL);
    assertThat(res.body()).doesNotContain("사용자 글");
  }

  @Test
  @DisplayName("전역 처리기를 거치지 않은 오류(/error)도 같은 모양")
  void errorPage() throws Exception {
    assertProblem(get("/api/probe/send-error"), 400, ApiException.DEFAULT_DETAIL);
  }

  @Test
  @DisplayName("본문이 64KB면 받는다")
  void bodyAtLimit() throws Exception {
    assertThat(postJson("/api/probe/a", padded(MAX)).statusCode()).isEqualTo(200);
  }

  @Test
  @DisplayName("본문이 64KB를 넘으면 413")
  void bodyTooLarge() throws Exception {
    assertProblem(postJson("/api/probe/a", padded(MAX + 1)), 413, ApiException.DEFAULT_DETAIL);
  }

  @Test
  @DisplayName("길이를 알리지 않고 나눠 보내도 64KB를 넘으면 413")
  void chunkedTooLarge() throws Exception {
    byte[] bytes = padded(MAX + 1).getBytes(StandardCharsets.UTF_8);
    var req =
        request("/api/probe/a")
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(bytes)))
            .build();
    assertProblem(send(req), 413, ApiException.DEFAULT_DETAIL);
  }

  @Test
  @DisplayName("길이를 알리지 않고 나눠 보내도 64KB 안이면 받는다")
  void chunkedAtLimit() throws Exception {
    byte[] bytes = padded(MAX).getBytes(StandardCharsets.UTF_8);
    var req =
        request("/api/probe/a")
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(bytes)))
            .build();
    assertThat(send(req).statusCode()).isEqualTo(200);
  }

  @Test
  @DisplayName("폼 형식 PUT도 길이를 알리지 않고 64KB를 넘으면 413")
  void chunkedFormTooLarge() throws Exception {
    byte[] bytes = ("a=" + "b".repeat(MAX)).getBytes(StandardCharsets.UTF_8);
    var req =
        request("/api/health")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .PUT(BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(bytes)))
            .build();
    assertProblem(send(req), 413, ApiException.DEFAULT_DETAIL);
  }

  // 정확히 size 바이트인 JSON. 글은 짧고 나머지는 공백이다.
  private static String padded(int size) {
    String head = "{\"text\":\"안녕\"}";
    return head + " ".repeat(size - head.getBytes(StandardCharsets.UTF_8).length);
  }

  private void assertProblem(HttpResponse<String> res, int status, String detail) {
    assertThat(res.statusCode()).isEqualTo(status);
    assertThat(res.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertThat(res.headers().firstValue("Cache-Control")).hasValue("no-store");
    JsonNode body = json.readTree(res.body());
    assertThat(body.get("status").asInt()).isEqualTo(status);
    assertThat(body.get("detail").asString()).isEqualTo(detail);
    assertThat(body.has("instance")).isFalse();
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return send(request(path).GET().build());
  }

  private HttpResponse<String> postJson(String path, String body)
      throws IOException, InterruptedException {
    return send(
        request(path)
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofString(body))
            .build());
  }

  private HttpResponse<String> send(HttpRequest req) throws IOException, InterruptedException {
    return http.send(req, HttpResponse.BodyHandlers.ofString());
  }
}
