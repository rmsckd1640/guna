package com.guna.interpret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 가짜 HTTP 서버로 요청 모양과 응답 읽기를 확인한다. 실제 Anthropic은 부르지 않는다. */
class AnthropicInterpreterTest {

  private static final Statements STATEMENTS = new Statements("민지", "A가 쓴 글", "준호", "B가 쓴 글", null);
  private static final String ANSWER_JSON =
      "{\"status\":\"ok\",\"message\":\"\",\"a_feeling\":\"A의 마음\","
          + "\"b_feeling\":\"B의 마음\",\"suggestion\":\"제안\"}";

  private final JsonMapper json = new JsonMapper();
  private final ConcurrentLinkedQueue<Captured> requests = new ConcurrentLinkedQueue<>();
  private final AtomicInteger failuresLeft = new AtomicInteger();
  private volatile int errorStatus = 500;
  private volatile String errorBody = error("api_error", null);
  private volatile String stopReason = "end_turn";
  private volatile String answerText = ANSWER_JSON;
  private volatile String usage =
      "{\"input_tokens\":1200,\"output_tokens\":300,"
          + "\"cache_read_input_tokens\":900,\"cache_creation_input_tokens\":0}";
  private HttpServer server;
  private AnthropicInterpreter interpreter;

  record Captured(String authorization, String body) {}

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          String body =
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
          requests.add(new Captured(exchange.getRequestHeaders().getFirst("Authorization"), body));
          byte[] out;
          int status;
          if (failuresLeft.getAndDecrement() > 0) {
            status = errorStatus;
            out = errorBody.getBytes(StandardCharsets.UTF_8);
          } else {
            status = 200;
            out = response().getBytes(StandardCharsets.UTF_8);
          }
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(status, out.length);
          exchange.getResponseBody().write(out);
          exchange.close();
        });
    server.start();
    interpreter =
        new AnthropicInterpreter(
            properties(2), "http://127.0.0.1:" + server.getAddress().getPort());
  }

  @AfterEach
  void stop() {
    interpreter.close();
    server.stop(0);
  }

  @Test
  @DisplayName("설계서 5.2대로 모델, 최대 토큰, 캐시 표시를 붙인 지시문, effort, JSON 형식을 보낸다")
  void requestShape() throws Exception {
    interpreter.interpret(STATEMENTS);

    Captured captured = requests.peek();
    // SDK 3.x는 키를 Authorization 헤더로 보낸다.
    assertThat(captured.authorization()).isEqualTo("Bearer test-key");
    JsonNode body = json.readTree(captured.body());
    assertThat(body.get("model").asString()).isEqualTo("claude-sonnet-5-5");
    assertThat(body.get("max_tokens").asLong()).isEqualTo(16000);
    assertThat(body.get("system").get(0).get("text").asString()).isEqualTo(prompt());
    assertThat(body.get("system").get(0).get("cache_control").get("type").asString())
        .isEqualTo("ephemeral");
    assertThat(body.get("output_config").get("effort").asString()).isEqualTo("medium");
    assertThat(body.get("output_config").get("format").get("type").asString())
        .isEqualTo("json_schema");
    assertThat(
            body.get("output_config").get("format").get("schema").get("properties").propertyNames())
        .containsExactlyInAnyOrder("status", "message", "a_feeling", "b_feeling", "suggestion");
    // 설계서 5.2: 다섯 칸 모두 필수.
    JsonNode schema = body.get("output_config").get("format").get("schema");
    assertThat(schema.get("required").valueStream().map(JsonNode::asString))
        .containsExactlyInAnyOrder("status", "message", "a_feeling", "b_feeling", "suggestion");
    assertThat(schema.get("properties").get("b_feeling").get("type").asString())
        .isEqualTo("string");
    assertThat(body.get("messages").get(0).get("role").asString()).isEqualTo("user");
    assertThat(body.has("thinking")).isFalse();
  }

  @Test
  @DisplayName("사용자 메시지는 설계서 5.2의 틀 그대로다")
  void userMessage() {
    assertThat(UserMessage.of(STATEMENTS))
        .isEqualTo(
            """
            A의 이름: 민지
            B의 이름: 준호

            <a_statement>
            A가 쓴 글
            </a_statement>

            <b_statement>
            B가 쓴 글
            </b_statement>\
            """);
  }

  @Test
  @DisplayName("관계가 있으면 이름 아래에 한 줄로 넣는다 (D-19)")
  void userMessageWithRelation() {
    assertThat(UserMessage.of(new Statements("민지", "A가 쓴 글", "준호", "B가 쓴 글", "친구")))
        .isEqualTo(
            """
            A의 이름: 민지
            B의 이름: 준호
            두 사람의 관계: 친구

            <a_statement>
            A가 쓴 글
            </a_statement>

            <b_statement>
            B가 쓴 글
            </b_statement>\
            """);
  }

  @Test
  @DisplayName("정상 응답이면 답과 토큰 수를 돌려준다")
  void readsAnswer() {
    AiReply reply = interpreter.interpret(STATEMENTS);

    assertThat(reply.stopReason()).isEqualTo("end_turn");
    assertThat(reply.answer().status()).isEqualTo("ok");
    assertThat(reply.answer().aFeeling()).isEqualTo("A의 마음");
    assertThat(reply.answer().bFeeling()).isEqualTo("B의 마음");
    assertThat(reply.answer().suggestion()).isEqualTo("제안");
    assertThat(reply.inputTokens()).isEqualTo(1200);
    assertThat(reply.outputTokens()).isEqualTo(300);
    assertThat(reply.formatFailed()).isFalse();
    assertThat(reply.cacheReadTokens()).isEqualTo(900L);
    assertThat(reply.cacheWriteTokens()).isEqualTo(0L);
  }

  @Test
  @DisplayName("거절이면 답을 읽지 않고 종료 사유만 돌려준다")
  void refusal() {
    stopReason = "refusal";
    AiReply reply = interpreter.interpret(STATEMENTS);
    assertThat(reply.stopReason()).isEqualTo("refusal");
    assertThat(reply.answer()).isNull();
  }

  @Test
  @DisplayName("길이 초과면 답을 읽지 않고 종료 사유만 돌려준다")
  void maxTokens() {
    stopReason = "max_tokens";
    AiReply reply = interpreter.interpret(STATEMENTS);
    assertThat(reply.stopReason()).isEqualTo("max_tokens");
    assertThat(reply.answer()).isNull();
    assertThat(reply.formatFailed()).isFalse();
  }

  @Test
  @DisplayName("답이 형식에 맞지 않으면 예외 없이 형식 실패와 토큰 수를 돌려준다")
  void formatFailure() {
    answerText = "{\"status\":\"ok\", 잘린 답";
    AiReply reply = interpreter.interpret(STATEMENTS);
    assertThat(reply.stopReason()).isEqualTo("end_turn");
    assertThat(reply.answer()).isNull();
    assertThat(reply.formatFailed()).isTrue();
    assertThat(reply.inputTokens()).isEqualTo(1200);
    assertThat(reply.outputTokens()).isEqualTo(300);
  }

  @Test
  @DisplayName("응답에 캐시 토큰이 없으면 0이 아니라 null이다")
  void missingCacheTokens() {
    usage = "{\"input_tokens\":1200,\"output_tokens\":300}";
    AiReply reply = interpreter.interpret(STATEMENTS);
    assertThat(reply.cacheReadTokens()).isNull();
    assertThat(reply.cacheWriteTokens()).isNull();
  }

  @Test
  @DisplayName("서버 오류는 SDK가 2번 더 시도한다 (설계서 5.3)")
  void retries() {
    failuresLeft.set(2);
    AiReply reply = interpreter.interpret(STATEMENTS);
    assertThat(requests).hasSize(3);
    assertThat(reply.answer()).isNotNull();
  }

  @Test
  @DisplayName("오류는 메시지를 읽지 않고 상태 코드와 오류 코드로 나눈다 (설계서 5.3)")
  void classifiesErrors() {
    record Case(int status, String type, String code, AiCallFailed.Kind kind) {}
    var temporary = AiCallFailed.Kind.TEMPORARY;
    var capacity = AiCallFailed.Kind.CAPACITY;
    List<Case> cases =
        List.of(
            new Case(429, "rate_limit_error", null, temporary),
            new Case(500, "api_error", null, temporary),
            new Case(529, "overloaded_error", null, temporary),
            new Case(429, "rate_limit_error", "enforced_spend_limit_reached", capacity),
            new Case(400, "invalid_request_error", null, capacity),
            new Case(401, "authentication_error", null, capacity),
            new Case(402, "billing_error", null, capacity),
            new Case(403, "permission_error", null, capacity),
            new Case(404, "not_found_error", null, capacity));
    try (var once =
        new AnthropicInterpreter(
            properties(0), "http://127.0.0.1:" + server.getAddress().getPort())) {
      for (Case c : cases) {
        failuresLeft.set(1);
        errorStatus = c.status();
        errorBody = error(c.type(), c.code());
        assertThatThrownBy(() -> once.interpret(STATEMENTS))
            .as("%d %s %s", c.status(), c.type(), c.code())
            .isInstanceOfSatisfying(
                AiCallFailed.class,
                e -> {
                  assertThat(e.kind()).isEqualTo(c.kind());
                  assertThat(e.status()).isEqualTo(c.status());
                  // 서버가 보낸 문장은 담지 않는다 (R-22).
                  assertThat(e.getMessage()).doesNotContain("서버 문장");
                });
      }
    }
  }

  @Test
  @DisplayName("응답을 받지 못하면 잠시 뒤 다시 할 오류다")
  void connectionFailure() {
    int port = server.getAddress().getPort();
    server.stop(0);
    try (var once = new AnthropicInterpreter(properties(0), "http://127.0.0.1:" + port)) {
      assertThatThrownBy(() -> once.interpret(STATEMENTS))
          .isInstanceOfSatisfying(
              AiCallFailed.class,
              e -> {
                assertThat(e.kind()).isEqualTo(AiCallFailed.Kind.TEMPORARY);
                assertThat(e.status()).isZero();
              });
    }
  }

  @Test
  @DisplayName("호출 기록의 모델은 설정 값, 지시문 버전은 지시문 파일 SHA-256의 앞 8자다 (설계서 3.3)")
  void modelAndPromptVersion() throws Exception {
    byte[] hash =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(prompt().getBytes(StandardCharsets.UTF_8));
    assertThat(interpreter.model()).isEqualTo("claude-sonnet-5-5");
    assertThat(interpreter.promptVersion())
        .isEqualTo(java.util.HexFormat.of().formatHex(hash).substring(0, 8));
    assertThat(AnthropicInterpreter.version("다른 지시문")).isNotEqualTo(interpreter.promptVersion());
  }

  @Test
  @DisplayName("키가 없으면 만들지 않는다")
  void needsKey() {
    var noKey =
        new AiProperties("", "claude-sonnet-5-5", Duration.ofSeconds(60), 2, 16000, "medium");
    assertThatThrownBy(() -> new AnthropicInterpreter(noKey))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  @DisplayName("설정과 글의 문자열에는 키와 글 내용이 나오지 않는다 (R-22)")
  void toStringHidesSecrets() {
    assertThat(properties(2).toString()).doesNotContain("test-key");
    assertThat(STATEMENTS.toString()).doesNotContain("민지", "A가 쓴 글", "B가 쓴 글");
    assertThat(new Statements("A", "글", "B", null, null).toString()).contains("bText=null");
  }

  @Test
  @DisplayName("설정이 틀리면 앱이 뜨지 않는다")
  void badProperties() {
    Duration t = Duration.ofSeconds(60);
    for (Runnable bad :
        List.<Runnable>of(
            () -> new AiProperties("k", "", t, 2, 16000, "medium"),
            () -> new AiProperties("k", "m", Duration.ZERO, 2, 16000, "medium"),
            () -> new AiProperties("k", "m", t, -1, 16000, "medium"),
            () -> new AiProperties("k", "m", t, null, 16000, "medium"),
            () -> new AiProperties("k", "m", t, 2, 0, "medium"),
            () -> new AiProperties("k", "m", t, 2, 16000, "huge"))) {
      assertThatThrownBy(bad::run).isInstanceOf(IllegalArgumentException.class);
    }
  }

  private static String error(String type, String code) {
    String details = code == null ? "" : ",\"details\":{\"error_code\":\"" + code + "\"}";
    return "{\"type\":\"error\",\"error\":{\"type\":\""
        + type
        + "\",\"message\":\"서버 문장\""
        + details
        + "}}";
  }

  private static AiProperties properties(int maxRetries) {
    return new AiProperties(
        "test-key", "claude-sonnet-5-5", Duration.ofSeconds(5), maxRetries, 16000, "medium");
  }

  private String response() {
    return """
    {"id":"msg_test","type":"message","role":"assistant","model":"claude-sonnet-5-5",
     "content":[{"type":"text","text":%s}],
     "stop_reason":"%s","stop_sequence":null,
     "usage":%s}
    """
        .formatted(json.writeValueAsString(answerText), stopReason, usage);
  }

  private static String prompt() throws IOException {
    try (var in = new ClassPathResource(AnthropicInterpreter.PROMPT_PATH).getInputStream()) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
