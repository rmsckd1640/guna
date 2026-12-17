package com.guna.common;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.guna.session.SessionLimits;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class LimitsTest {

  private static final DataSize KB64 = DataSize.ofKilobytes(64);

  @Test
  @DisplayName("글자 수 설정이 0 이하이면 앱이 뜨지 않는다")
  void inputCounts() {
    assertThatThrownBy(() -> new InputLimits(0, 8, 300, KB64))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new InputLimits(2000, -1, 300, KB64))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new InputLimits(2000, 8, 0, KB64))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("본문 크기 설정이 없거나 0이면 앱이 뜨지 않는다")
  void bodyMax() {
    assertThatThrownBy(() -> new InputLimits(2000, 8, 300, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new InputLimits(2000, 8, 300, DataSize.ofBytes(0)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("세션 기한 설정이 없거나 0 이하이면 앱이 뜨지 않는다")
  void sessionWait() {
    Duration day = Duration.ofDays(1);
    for (Duration bad : new Duration[] {null, Duration.ZERO, Duration.ofDays(-1)}) {
      assertThatThrownBy(() -> new SessionLimits(bad, day, day, day))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> new SessionLimits(day, bad, day, day))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> new SessionLimits(day, day, bad, day))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> new SessionLimits(day, day, day, bad))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Test
  @DisplayName("보관 기간이 하루 단위가 아니면 앱이 뜨지 않는다")
  void keepInDays() {
    Duration day = Duration.ofDays(1);
    assertThatThrownBy(() -> new SessionLimits(day, day, Duration.ofHours(36), day))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
