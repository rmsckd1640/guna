package com.guna.common;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * HSTS 헤더 (설계서 4.3). prod에서만 켠다.
 *
 * @param maxAge 브라우저가 HTTPS만 쓰도록 기억하는 시간. 0이면 헤더를 붙이지 않는다.
 */
@ConfigurationProperties("guna.hsts")
public record HstsProperties(Duration maxAge) {

  public HstsProperties {
    if (maxAge == null || maxAge.isNegative()) {
      throw new IllegalArgumentException("guna.hsts.max-age는 0 이상이어야 합니다.");
    }
  }

  /** 붙일 헤더 값. 끈 상태면 {@code null}. */
  String headerValue() {
    return maxAge.isZero() ? null : "max-age=" + maxAge.toSeconds();
  }
}
