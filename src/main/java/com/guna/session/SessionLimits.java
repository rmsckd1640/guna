package com.guna.session;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 세션 기한.
 *
 * @param waitForB B가 쓰지 않은 세션을 지우고 링크를 닫기까지의 기간 (R-40)
 */
@ConfigurationProperties("guna.session")
public record SessionLimits(Duration waitForB) {

  // 설정이 빠지거나 틀리면 첫 요청이 아니라 앱이 뜰 때 실패하게 한다.
  public SessionLimits {
    if (waitForB == null || waitForB.isNegative() || waitForB.isZero()) {
      throw new IllegalArgumentException("guna.session.wait-for-b는 0보다 커야 합니다.");
    }
  }
}
