package com.guna.interpret;

import java.time.Duration;

/**
 * 한 번 부른 결과. 결과를 어떻게 저장할지는 T-31에서 정한다.
 *
 * @param stopReason 종료 사유 ({@code end_turn}, {@code refusal}, {@code max_tokens} 등)
 * @param answer 종료 사유가 {@code end_turn}일 때만 있다
 * @param took 재시도를 포함해 걸린 시간
 */
public record AiReply(
    String stopReason,
    Answer answer,
    long inputTokens,
    long outputTokens,
    long cacheReadTokens,
    long cacheWriteTokens,
    Duration took) {

  @Override
  public String toString() {
    return "AiReply[stopReason="
        + stopReason
        + ", answer="
        + (answer == null ? "없음" : "있음")
        + ", in="
        + inputTokens
        + ", out="
        + outputTokens
        + ", cacheRead="
        + cacheReadTokens
        + ", cacheWrite="
        + cacheWriteTokens
        + ", took="
        + took.toMillis()
        + "ms]";
  }
}
