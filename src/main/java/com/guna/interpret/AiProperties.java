package com.guna.interpret;

import java.time.Duration;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Anthropic 호출 설정 (설계서 5.2, 5.3, 9).
 *
 * @param apiKey 비어 있으면 실제 호출을 하지 않는다. 로그와 {@link #toString()}에 나오지 않는다.
 * @param model 모델 이름 (D-18)
 * @param timeout 시도마다의 제한 시간
 * @param maxRetries SDK가 더 시도하는 횟수
 * @param maxTokens 답의 최대 토큰 수
 * @param effort {@code low}, {@code medium}, {@code high}, {@code xhigh}, {@code max}
 */
@ConfigurationProperties("guna.ai")
public record AiProperties(
    String apiKey,
    String model,
    Duration timeout,
    Integer maxRetries,
    long maxTokens,
    String effort) {

  private static final Set<String> EFFORTS = Set.of("low", "medium", "high", "xhigh", "max");

  // 설정이 빠지거나 틀리면 첫 호출이 아니라 앱이 뜰 때 실패하게 한다. 키는 local에서만 비어 있어도 된다 (예시 결과 모드, T-32).
  // local이 아닌데 키가 비면 AiConfig가 앱을 멈춘다.
  public AiProperties {
    if (model == null || model.isBlank()) {
      throw new IllegalArgumentException("guna.ai.model이 비어 있습니다.");
    }
    if (timeout == null || timeout.isNegative() || timeout.isZero()) {
      throw new IllegalArgumentException("guna.ai.timeout은 0보다 커야 합니다.");
    }
    if (maxRetries == null || maxRetries < 0 || maxTokens <= 0) {
      throw new IllegalArgumentException("guna.ai.max-retries와 max-tokens가 틀렸습니다.");
    }
    if (effort == null || !EFFORTS.contains(effort)) {
      throw new IllegalArgumentException("guna.ai.effort가 틀렸습니다.");
    }
  }

  public boolean hasApiKey() {
    return apiKey != null && !apiKey.isBlank();
  }

  @Override
  public String toString() {
    return "AiProperties[apiKey="
        + (hasApiKey() ? "(있음)" : "(없음)")
        + ", model="
        + model
        + ", timeout="
        + timeout
        + ", maxRetries="
        + maxRetries
        + ", maxTokens="
        + maxTokens
        + ", effort="
        + effort
        + "]";
  }
}
