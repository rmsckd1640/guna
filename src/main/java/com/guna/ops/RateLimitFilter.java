package com.guna.ops;

import com.guna.common.ProblemWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Optional;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 같은 IP에서 보내는 요청(A-01, A-03, A-04, A-05, A-07)이 너무 많으면 {@code 429}와 {@code Retry-After}로 답한다 (R-50,
 * 설계서 7).
 *
 * <p>접속 기록 필터 안쪽에서 돌아 {@code 429}도 접속 기록에 남는다. 본문 크기 필터보다 바깥에서 돌아, 본문이 너무 큰 요청도 횟수에 센다. IP는 {@code
 * getRemoteAddr()}만 읽고, IPv6는 앞 64비트로 묶어 센다 (R-50, D-2).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 3)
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
      Optional<Duration> wait = limiter.acquire(key(request.getRemoteAddr()));
      if (wait.isPresent()) {
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(seconds(wait.get())));
        problems.write(response, HttpStatus.TOO_MANY_REQUESTS, DETAIL);
        return;
      }
    }
    chain.doFilter(request, response);
  }

  /**
   * 세는 단위. IPv4는 주소 그대로, IPv6는 앞 64비트가 같으면 같은 IP로 센다 (R-50). IPv6는 집이나 기기 하나가 /64 묶음을 통째로 받아, 주소만
   * 바꿔 제한을 피할 수 있기 때문이다.
   */
  static String key(String ip) {
    if (ip == null || ip.indexOf(':') < 0) {
      return ip;
    }
    try {
      // 숫자로 된 주소라 이름을 찾지 않는다. IPv4를 담은 IPv6(::ffff:1.2.3.4)는 IPv4로 읽힌다.
      InetAddress address = InetAddress.getByName(ip);
      if (!(address instanceof Inet6Address)) {
        return address.getHostAddress();
      }
      byte[] bytes = address.getAddress();
      StringBuilder prefix = new StringBuilder();
      for (int i = 0; i < 8; i += 2) {
        prefix.append(Integer.toHexString(((bytes[i] & 0xff) << 8) | (bytes[i + 1] & 0xff)));
        prefix.append(':');
      }
      return prefix.append(":/64").toString();
    } catch (UnknownHostException e) {
      return ip;
    }
  }

  /** 초 단위로 올림한다. 적어도 1초. */
  static long seconds(Duration wait) {
    long seconds = wait.toSeconds() + (wait.toNanosPart() > 0 ? 1 : 0);
    return Math.max(1, seconds);
  }
}
