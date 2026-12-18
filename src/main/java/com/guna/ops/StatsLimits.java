package com.guna.ops;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 하루 집계 설정 (설계서 6).
 *
 * @param every 하루 집계 주기. 배포 간격보다 짧아야 하루가 빠지지 않는다.
 */
@ConfigurationProperties("guna.stats")
public record StatsLimits(Duration every) {

  // 설정이 빠지거나 틀리면 앱이 뜰 때 실패하게 한다.
  public StatsLimits {
    if (every == null || every.isNegative() || every.isZero()) {
      throw new IllegalArgumentException("guna.stats.every는 0보다 커야 합니다.");
    }
  }
}
