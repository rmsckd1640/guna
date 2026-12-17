package com.guna.session;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 세션 기한.
 *
 * @param waitForB B가 쓰지 않은 세션을 지우고 링크를 닫기까지의 기간 (R-40)
 * @param analysis B가 글을 낸 뒤 답을 기다리고 다시 시도할 수 있는 기간 (R-48)
 * @param keep 세션을 만든 때부터 B까지 쓴 세션을 지우기까지의 기간 (R-41)
 * @param resultView 답이 온 때부터 결과를 볼 수 있는 기간 (R-48)
 */
@ConfigurationProperties("guna.session")
public record SessionLimits(
    Duration waitForB, Duration analysis, Duration keep, Duration resultView) {

  // 설정이 빠지거나 틀리면 첫 요청이 아니라 앱이 뜰 때 실패하게 한다.
  public SessionLimits {
    positive("wait-for-b", waitForB);
    positive("analysis", analysis);
    positive("keep", keep);
    positive("result-view", resultView);
    if (keep.toDays() < 1 || !keep.equals(Duration.ofDays(keep.toDays()))) {
      // SQL에서 make_interval(days => ...)로 쓰므로 하루 단위여야 한다.
      throw new IllegalArgumentException("guna.session.keep은 하루 단위여야 합니다.");
    }
  }

  private static void positive(String name, Duration value) {
    if (value == null || value.isNegative() || value.isZero()) {
      throw new IllegalArgumentException("guna.session." + name + "는 0보다 커야 합니다.");
    }
  }
}
