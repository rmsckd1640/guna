package com.guna.ops;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 요청 횟수 제한 (R-50, 설계서 7). 같은 IP에서 보내는 요청(A-01, A-03, A-04, A-05, A-07)을 합쳐 {@code per} 동안 {@code
 * requests}번까지 받는다.
 *
 * @param requests 받는 횟수
 * @param per 세는 시간
 */
@ConfigurationProperties("guna.rate-limit")
public record RateLimits(int requests, Duration per) {

  // 설정이 빠지거나 틀리면 앱이 뜰 때 실패하게 한다.
  public RateLimits {
    if (requests <= 0) {
      throw new IllegalArgumentException("guna.rate-limit.requests는 0보다 커야 합니다.");
    }
    if (per == null || per.isNegative() || per.isZero()) {
      throw new IllegalArgumentException("guna.rate-limit.per는 0보다 커야 합니다.");
    }
  }
}
