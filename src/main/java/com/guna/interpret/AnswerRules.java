package com.guna.interpret;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 답 만들기 규칙 (설계서 5.1, 5.3).
 *
 * @param minText 두 글 모두 공백을 뺀 글자가 이만큼은 있어야 AI를 부른다 (R-67)
 * @param regenerations 형식이 깨진 답을 다시 만드는 횟수
 * @param exampleDelay 예시 결과 모드에서 답하기 전에 기다리는 시간 (설계서 9)
 * @param regenerateWithin 생성을 시작한 때부터 이 시간 안일 때만 다시 만든다. 다시 만들어도 멈춘 생성 복구 전에 끝나게 하기 위해서다.
 * @param stuckAfter 생성을 시작한 뒤 이만큼 지나도 {@code generating}이면 멈춘 것으로 보고 오류로 바꾼다 (R-12, 설계서 5.4). 다시
 *     만들기를 시작하는 마감({@code regenerateWithin})보다 길어야 한다. 다시 만든 답이 끝나는 때(마감 + 한 번 부르는 최악 약 1분 30초)까지
 *     여유를 두는 것은 설정 값으로 맞춘다 (설계서 5.3).
 * @param recoverEvery 멈춘 생성을 찾는 주기
 */
@ConfigurationProperties("guna.answer")
public record AnswerRules(
    int minText,
    int regenerations,
    Duration regenerateWithin,
    Duration exampleDelay,
    Duration stuckAfter,
    Duration recoverEvery) {

  // 설정이 빠지거나 틀리면 첫 요청이 아니라 앱이 뜰 때 실패하게 한다.
  public AnswerRules {
    if (minText <= 0) {
      throw new IllegalArgumentException("guna.answer.min-text는 0보다 커야 합니다.");
    }
    if (regenerations < 0) {
      throw new IllegalArgumentException("guna.answer.regenerations는 0 이상이어야 합니다.");
    }
    if (regenerateWithin == null || regenerateWithin.isNegative()) {
      throw new IllegalArgumentException("guna.answer.regenerate-within은 0 이상이어야 합니다.");
    }
    if (exampleDelay == null || exampleDelay.isNegative()) {
      throw new IllegalArgumentException("guna.answer.example-delay는 0 이상이어야 합니다.");
    }
    if (stuckAfter == null || stuckAfter.compareTo(regenerateWithin) <= 0) {
      throw new IllegalArgumentException("guna.answer.stuck-after는 regenerate-within보다 길어야 합니다.");
    }
    if (recoverEvery == null || recoverEvery.isNegative() || recoverEvery.isZero()) {
      throw new IllegalArgumentException("guna.answer.recover-every는 0보다 커야 합니다.");
    }
  }
}
