package com.guna.ops;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * IP마다 최근 {@code per} 동안 받은 요청의 시각을 들고, {@code requests}개가 차면 막는다(슬라이딩 창). 막은 요청은 세지 않는다. 카운터는 서버
 * 메모리에 두고, 서버가 다시 뜨면 처음부터 센다 (설계서 1, 7).
 */
@Component
public class RateLimiter {

  private final RateLimits limits;
  private final Clock clock;
  private final Map<String, Deque<Instant>> seen = new ConcurrentHashMap<>();

  public RateLimiter(RateLimits limits, Clock clock) {
    this.limits = limits;
    this.clock = clock;
  }

  /** 받으면 빈 값, 막으면 다시 받을 수 있을 때까지 남은 시간. */
  public Optional<Duration> acquire(String ip) {
    Instant now = clock.instant();
    Duration[] wait = {null};
    // compute는 같은 IP에 대해 한 번에 하나씩 돈다.
    seen.compute(
        ip,
        (key, times) -> {
          Deque<Instant> list = times == null ? new ArrayDeque<>() : times;
          drop(list, now);
          if (list.size() >= limits.requests()) {
            wait[0] = Duration.between(now, list.peekFirst().plus(limits.per()));
          } else {
            list.addLast(now);
          }
          return list;
        });
    return Optional.ofNullable(wait[0]);
  }

  /** 창이 지난 IP를 지워 메모리가 늘지 않게 한다. */
  @Scheduled(
      initialDelayString = "${guna.rate-limit.per}",
      fixedDelayString = "${guna.rate-limit.per}")
  public void forget() {
    Instant now = clock.instant();
    for (String ip : seen.keySet()) {
      seen.computeIfPresent(
          ip,
          (key, list) -> {
            drop(list, now);
            return list.isEmpty() ? null : list;
          });
    }
  }

  int size() {
    return seen.size();
  }

  private void drop(Deque<Instant> list, Instant now) {
    Instant from = now.minus(limits.per());
    while (!list.isEmpty() && !list.peekFirst().isAfter(from)) {
      list.removeFirst();
    }
  }
}
