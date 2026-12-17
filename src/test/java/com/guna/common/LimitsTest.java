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
    assertThatThrownBy(() -> new SessionLimits(null)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SessionLimits(Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SessionLimits(Duration.ofDays(-1)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
