package com.guna.ops;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 세션 밖의 보관 기간과 삭제 작업 주기 (설계서 6). 세션의 보관 기간은 {@code guna.session.keep}이다.
 *
 * @param feedback 마지막으로 응답한 때부터 응답을 지우기까지 (R-42)
 * @param opinions 의견을 지우기까지 (R-49)
 * @param accessLogs 접속 기록을 지우기까지 (R-43)
 * @param llmCalls 호출 기록을 지우기까지 (R-46)
 * @param cleanupEvery 삭제 작업 주기
 */
@ConfigurationProperties("guna.retention")
public record RetentionLimits(
    Duration feedback,
    Duration opinions,
    Duration accessLogs,
    Duration llmCalls,
    Duration cleanupEvery) {

  // 설정이 빠지거나 틀리면 앱이 뜰 때 실패하게 한다.
  public RetentionLimits {
    positive("feedback", feedback);
    positive("opinions", opinions);
    positive("access-logs", accessLogs);
    positive("llm-calls", llmCalls);
    positive("cleanup-every", cleanupEvery);
  }

  private static void positive(String name, Duration value) {
    if (value == null || value.isNegative() || value.isZero()) {
      throw new IllegalArgumentException("guna.retention." + name + "는 0보다 커야 합니다.");
    }
  }
}
