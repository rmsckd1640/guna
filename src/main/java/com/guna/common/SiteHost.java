package com.guna.common;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 대표 주소 (설계서 4.3). {@code redirectFrom}의 주소로 들어온 요청을 {@code host}로 넘긴다. 비어 있으면(local, 테스트) 넘기지 않는다.
 *
 * @param host 대표 주소. 예: {@code guna.kr}
 * @param redirectFrom 대표 주소로 넘길 다른 주소. 예: {@code guna.fly.dev}, {@code www.guna.kr}
 */
@ConfigurationProperties("guna.site")
public record SiteHost(String host, List<String> redirectFrom) {

  public SiteHost {
    redirectFrom = redirectFrom == null ? List.of() : List.copyOf(redirectFrom);
    if (!redirectFrom.isEmpty() && (host == null || host.isBlank())) {
      throw new IllegalArgumentException("guna.site.redirect-from을 쓰려면 guna.site.host가 있어야 합니다.");
    }
  }
}
