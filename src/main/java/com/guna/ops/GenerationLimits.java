package com.guna.ops;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 답 만들기의 하루 상한 (R-51, 설계서 7, 9).
 *
 * @param dailyCap 한국 시간 자정부터 실제로 AI를 부를 수 있는 횟수. 환경 변수 {@code DAILY_GENERATION_CAP}으로 바꾼다.
 * @param warnAt 상한의 이 비율에 닿으면 운영자에게 미리 알린다. 0보다 크고 1보다 작다.
 */
@ConfigurationProperties("guna.generation")
public record GenerationLimits(int dailyCap, double warnAt) {

  // 설정이 빠지거나 틀리면 앱이 뜰 때 실패하게 한다.
  public GenerationLimits {
    if (dailyCap <= 0) {
      throw new IllegalArgumentException("guna.generation.daily-cap은 0보다 커야 합니다.");
    }
    if (!(warnAt > 0 && warnAt < 1)) {
      throw new IllegalArgumentException("guna.generation.warn-at은 0보다 크고 1보다 작아야 합니다.");
    }
  }

  /** 미리 알리는 호출 수. 상한의 {@code warnAt} 비율을 올림한다. */
  public long warnCount() {
    // double 곱셈 오차(100 × 0.7 = 70.00000000000001)로 한 칸 밀리지 않게 십진수로 센다.
    return BigDecimal.valueOf(dailyCap)
        .multiply(BigDecimal.valueOf(warnAt))
        .setScale(0, RoundingMode.CEILING)
        .longValueExact();
  }
}
