package com.guna.interpret;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicInvalidDataException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.EnforcedSpendLimitReachedException;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.models.messages.StructuredOutputConfig;
import com.anthropic.models.messages.TextBlock;
import com.anthropic.models.messages.TextBlockParam;
import com.guna.interpret.AiCallFailed.Kind;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.core.io.ClassPathResource;

/**
 * Anthropic API로 두 글을 해석한다 (설계서 5.2). 클라이언트는 앱에 하나만 두고, 키를 직접 넣어 만든다. {@code fromEnv()}는 키가 없어도 다른
 * 인증 정보로 실제 호출할 수 있어서 쓰지 않는다.
 */
public class AnthropicInterpreter implements Interpreter, AutoCloseable {

  static final String PROMPT_PATH = "prompts/interpret-prompt.md";

  private final AnthropicClient client;
  private final AiProperties properties;
  private final String systemPrompt;
  private final String promptVersion;

  public AnthropicInterpreter(AiProperties properties) {
    this(properties, null);
  }

  /** 테스트에서 가짜 서버로 보내려고 주소를 바꿀 수 있다. */
  AnthropicInterpreter(AiProperties properties, String baseUrl) {
    this(properties, baseUrl, loadPrompt());
  }

  /** 지시문 시험이 다른 지시문과 견줘 보려고 지시문을 바꿔 넣을 수 있다 (설계서 10). */
  AnthropicInterpreter(AiProperties properties, String baseUrl, String systemPrompt) {
    if (!properties.hasApiKey()) {
      throw new IllegalStateException("API 키가 없습니다.");
    }
    AnthropicOkHttpClient.Builder builder =
        AnthropicOkHttpClient.builder()
            .apiKey(properties.apiKey())
            .timeout(properties.timeout())
            .maxRetries(properties.maxRetries());
    if (baseUrl != null) {
      builder.baseUrl(baseUrl);
    }
    this.client = builder.build();
    this.properties = properties;
    this.systemPrompt = systemPrompt;
    this.promptVersion = version(systemPrompt);
  }

  /**
   * 한 번 부른다. 재시도는 SDK에 맡긴다. 형식 변환 실패는 예외 대신 {@link AiReply#formatFailed()}로 돌려준다. 그 밖의 SDK 예외도 메시지를
   * 로그에 남기지 않는다 (설계서 8).
   */
  public AiReply interpret(Statements statements) {
    StructuredMessageCreateParams<Answer> params = params(statements);
    long started = System.nanoTime();
    StructuredMessage<Answer> message;
    try {
      message = client.messages().create(params);
    } catch (RuntimeException e) {
      throw classify(e);
    }
    Duration took = Duration.ofNanos(System.nanoTime() - started);

    String stopReason = message.stopReason().map(StopReason::asString).orElse("");
    // 답을 읽기 전에 종료 사유를 먼저 본다 (설계서 5.3). 거절이나 잘린 답은 형식이 맞지 않을 수 있다.
    Answer answer = null;
    boolean formatFailed = false;
    if ("end_turn".equals(stopReason)) {
      try {
        answer =
            message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(text -> text.text())
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        formatFailed = answer == null;
      } catch (AnthropicInvalidDataException e) {
        // 예외 메시지에 답 원문이 들어 있으므로 버린다 (설계서 8).
        formatFailed = true;
      }
    }
    var usage = message.usage();
    String raw =
        message.rawMessage().content().stream()
            .flatMap(block -> block.text().stream())
            .map(TextBlock::text)
            .findFirst()
            .orElse(null);
    return new AiReply(
        stopReason,
        answer,
        formatFailed,
        usage.inputTokens(),
        usage.outputTokens(),
        usage.cacheReadInputTokens().orElse(null),
        usage.cacheCreationInputTokens().orElse(null),
        took,
        raw);
  }

  /**
   * 메시지를 읽지 않고 종류로 나눈다 (설계서 5.3). SDK가 다시 시도하는 것(연결 오류, 시간 초과, 408, 409, 429, 5xx)은 잠시 뒤 다시 하면 될 수
   * 있다. 등급의 지출 상한 429와 그 밖의 4xx(직접 정한 월 한도 400, 인증 실패, 결제 문제, 모델 없음 등)는 운영자가 손봐야 한다.
   */
  static AiCallFailed classify(RuntimeException e) {
    String name = e.getClass().getSimpleName();
    if (e instanceof AnthropicServiceException s) {
      int status = s.statusCode();
      boolean spendCap =
          e instanceof EnforcedSpendLimitReachedException
              || s.errorCode().filter("enforced_spend_limit_reached"::equals).isPresent();
      boolean retryable = status == 408 || status == 409 || status == 429 || status >= 500;
      Kind kind = retryable && !spendCap ? Kind.TEMPORARY : Kind.CAPACITY;
      return new AiCallFailed(kind, status, name);
    }
    return new AiCallFailed(Kind.TEMPORARY, 0, name);
  }

  StructuredMessageCreateParams<Answer> params(Statements statements) {
    return MessageCreateParams.builder()
        .model(properties.model())
        .maxTokens(properties.maxTokens())
        // 지시문 전체에 캐시 표시를 붙인다. 스키마와 지시문은 매번 똑같이 보내야 캐시가 유지된다.
        .systemOfTextBlockParams(
            List.of(
                TextBlockParam.builder()
                    .text(systemPrompt)
                    .cacheControl(CacheControlEphemeral.builder().build())
                    .build()))
        .outputConfig(
            StructuredOutputConfig.<Answer>builder()
                .effort(OutputConfig.Effort.of(properties.effort().toLowerCase(Locale.ROOT)))
                .format(Answer.class)
                .build())
        .addUserMessage(UserMessage.of(statements))
        .build();
  }

  @Override
  public String model() {
    return properties.model();
  }

  @Override
  public String promptVersion() {
    return promptVersion;
  }

  /** 지시문 파일 내용의 SHA-256 앞 8자 (설계서 3.3). 지시문을 고치면 바뀐다. */
  static String version(String prompt) {
    try {
      byte[] hash =
          MessageDigest.getInstance("SHA-256").digest(prompt.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash).substring(0, 8);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256을 쓸 수 없습니다.", e);
    }
  }

  private static String loadPrompt() {
    try (var in = new ClassPathResource(PROMPT_PATH).getInputStream()) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException("지시문 파일을 읽지 못했습니다.", e);
    }
  }

  @Override
  public void close() {
    client.close();
  }
}
