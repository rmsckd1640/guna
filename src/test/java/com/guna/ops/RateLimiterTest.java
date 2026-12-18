package com.guna.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RateLimiterTest {

  private final MovingClock clock = new MovingClock(Instant.parse("2026-12-17T03:00:00Z"));
  private final RateLimiter limiter =
      new RateLimiter(new RateLimits(3, Duration.ofMinutes(1)), clock);

  @Test
  @DisplayName("1분에 정한 횟수까지 받고, 넘으면 가장 오래된 요청이 빠질 때까지 남은 시간을 준다")
  void limits() {
    assertThat(limiter.acquire("1.1.1.1")).isEmpty();
    clock.move(Duration.ofSeconds(10));
    assertThat(limiter.acquire("1.1.1.1")).isEmpty();
    assertThat(limiter.acquire("1.1.1.1")).isEmpty();
    clock.move(Duration.ofSeconds(27));

    assertThat(limiter.acquire("1.1.1.1")).contains(Duration.ofSeconds(23));
  }

  @Test
  @DisplayName("막은 요청은 세지 않고, 1분이 지난 요청이 빠지면 다시 받는다")
  void slides() {
    limiter.acquire("1.1.1.1");
    clock.move(Duration.ofSeconds(30));
    limiter.acquire("1.1.1.1");
    limiter.acquire("1.1.1.1");
    for (int i = 0; i < 5; i++) {
      assertThat(limiter.acquire("1.1.1.1")).isPresent();
    }

    clock.move(Duration.ofSeconds(30));
    assertThat(limiter.acquire("1.1.1.1")).isEmpty();
    assertThat(limiter.acquire("1.1.1.1")).contains(Duration.ofSeconds(30));
  }

  @Test
  @DisplayName("IP마다 따로 센다")
  void perIp() {
    limiter.acquire("1.1.1.1");
    limiter.acquire("1.1.1.1");
    limiter.acquire("1.1.1.1");

    assertThat(limiter.acquire("1.1.1.1")).isPresent();
    assertThat(limiter.acquire("2.2.2.2")).isEmpty();
  }

  @Test
  @DisplayName("1분 넘게 요청이 없던 IP는 지워 메모리가 늘지 않는다")
  void forgets() {
    limiter.acquire("1.1.1.1");
    clock.move(Duration.ofSeconds(30));
    limiter.acquire("2.2.2.2");
    clock.move(Duration.ofSeconds(30));

    limiter.forget();

    assertThat(limiter.size()).isEqualTo(1);
    assertThat(limiter.acquire("1.1.1.1")).isEmpty();
  }

  @Test
  @DisplayName("Retry-After는 초로 올림하고, 적어도 1초다")
  void seconds() {
    assertThat(RateLimitFilter.seconds(Duration.ofSeconds(23))).isEqualTo(23);
    assertThat(RateLimitFilter.seconds(Duration.ofMillis(22_001))).isEqualTo(23);
    assertThat(RateLimitFilter.seconds(Duration.ofMillis(10))).isEqualTo(1);
    assertThat(RateLimitFilter.seconds(Duration.ZERO)).isEqualTo(1);
  }

  @Test
  @DisplayName("IPv6는 앞 64비트가 같으면 같은 IP로 세고, IPv4는 주소 그대로 센다 (R-50)")
  void keys() {
    assertThat(RateLimitFilter.key("2001:db8:1:2::a"))
        .isEqualTo(RateLimitFilter.key("2001:db8:1:2:ffff:ffff:ffff:ffff"))
        .isEqualTo("2001:db8:1:2::/64");
    assertThat(RateLimitFilter.key("2001:0db8:0001:0003:0:0:0:1")).isEqualTo("2001:db8:1:3::/64");
    assertThat(RateLimitFilter.key("0:0:0:0:0:0:0:1")).isEqualTo("0:0:0:0::/64");
    assertThat(RateLimitFilter.key("::ffff:1.2.3.4")).isEqualTo("1.2.3.4");
    assertThat(RateLimitFilter.key("1.2.3.4")).isEqualTo("1.2.3.4");
    assertThat(RateLimitFilter.key("1.2.3.5")).isEqualTo("1.2.3.5");
  }

  private static final class MovingClock extends Clock {

    private Instant now;

    MovingClock(Instant now) {
      this.now = now;
    }

    void move(Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }
}
