package com.guna.ops;

import com.guna.common.ProblemWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 같은 IP에서 보내는 요청(A-01, A-03, A-04, A-05)이 너무 많으면 {@code 429}와 {@code Retry-After}로 답한다 (R-50, 설계서
 * 7).
 *
 * <p>접속 기록 필터 안쪽에서 돌아 {@code 429}도 접속 기록에 남는다. 본문 크기 필터보다 바깥에서 돌아, 본문이 너무 큰 요청도 횟수에 센다. IP는 {@code
 * getRemoteAddr()}만 읽는다 (D-2).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class RateLimitFilter extends OncePerRequestFilter {

  /** 명세서 1.7 */
  static final String DETAIL = "요청이 너무 많아요. 잠시 뒤 다시 시도해주세요.";

  private final RateLimiter limiter;
  private final ProblemWriter problems;

  public RateLimitFilter(RateLimiter limiter, ProblemWriter problems) {
    this.limiter = limiter;
    this.problems = problems;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (Routes.send(request)) {
      Optional<Duration> wait = limiter.acquire(request.getRemoteAddr());
      if (wait.isPresent()) {
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(seconds(wait.get())));
        problems.write(response, HttpStatus.TOO_MANY_REQUESTS, DETAIL);
        return;
      }
    }
    chain.doFilter(request, response);
  }

  /** 초 단위로 올림한다. 적어도 1초. */
  static long seconds(Duration wait) {
    long seconds = wait.toSeconds() + (wait.toNanosPart() > 0 ? 1 : 0);
    return Math.max(1, seconds);
  }
}
