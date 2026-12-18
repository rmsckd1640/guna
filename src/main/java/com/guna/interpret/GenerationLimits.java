package com.guna.interpret;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 답 만들기의 하루 상한 (R-51, 설계서 7, 9).
 *
 * @param dailyCap 한국 시간 자정부터 실제로 AI를 부를 수 있는 횟수. 환경 변수 {@code DAILY_GENERATION_CAP}으로 바꾼다.
 */
@ConfigurationProperties("guna.generation")
public record GenerationLimits(int dailyCap) {

  // 설정이 빠지거나 틀리면 앱이 뜰 때 실패하게 한다.
  public GenerationLimits {
    if (dailyCap <= 0) {
      throw new IllegalArgumentException("guna.generation.daily-cap은 0보다 커야 합니다.");
    }
  }
}
