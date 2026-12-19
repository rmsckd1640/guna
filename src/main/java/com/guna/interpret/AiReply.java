package com.guna.interpret;

import java.time.Duration;

/**
 * 한 번 부른 결과. 저장과 다시 부르기는 {@link AnswerWork}가 정한다 (설계서 5.3).
 *
 * @param stopReason 종료 사유 ({@code end_turn}, {@code refusal}, {@code max_tokens} 등)
 * @param answer 종료 사유가 {@code end_turn}이고 형식 변환에 성공했을 때만 있다
 * @param formatFailed 종료 사유는 {@code end_turn}인데 답을 정해진 형식으로 바꾸지 못했다 (설계서 5.3)
 * @param cacheReadTokens 응답에 없으면 {@code null} (0과 구분한다, 설계서 3.3)
 * @param cacheWriteTokens 응답에 없으면 {@code null}
 * @param took 재시도를 포함해 걸린 시간
 * @param raw AI가 쓴 글 그대로. 사용자 글이 섞일 수 있으므로 로그·DB·오류 추적에 넣지 않는다 (R-22). 지시문 시험(T-35)만 읽는다. 없으면
 *     {@code null}
 */
public record AiReply(
    String stopReason,
    Answer answer,
    boolean formatFailed,
    long inputTokens,
    long outputTokens,
    Long cacheReadTokens,
    Long cacheWriteTokens,
    Duration took,
    String raw) {

  @Override
  public String toString() {
    return "AiReply[stopReason="
        + stopReason
        + ", answer="
        + (answer == null ? "없음" : "있음")
        + ", formatFailed="
        + formatFailed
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
