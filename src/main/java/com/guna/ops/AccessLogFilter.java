package com.guna.ops;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * 접속 기록을 남긴다 (R-43, R-47, 설계서 3.4). 화면 첫 접속과 보내는 요청(A-01, A-03, A-04, A-05, A-07)만 남긴다. 상태
 * 조회(A-02)와 {@code /api/health}는 자주 와서 남기지 않는다.
 *
 * <p>요청 횟수 제한과 본문 크기 필터보다 바깥에서 돌아, 막힌 요청({@code 429}, {@code 413})도 응답 코드와 함께 남긴다. IP는 {@code
 * getRemoteAddr()}만 읽는다. 프록시 뒤에서 실제 IP로 바꾸는 일은 부트 설정({@code server.forward-headers-strategy})에 맡긴다
 * (D-2).
 *
 * <p>응답 본문은 모아 두었다가 기록을 넣은 다음에 내보낸다. 먼저 내보내면 손님이 응답을 받은 뒤에야 기록이 들어갈 수 있다. 남기는 응답은 화면과 작은 JSON뿐이라 모아
 * 두어도 된다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class AccessLogFilter extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(AccessLogFilter.class);

  private final AccessLogRepository logs;
  private final Clock clock;

  public AccessLogFilter(AccessLogRepository logs, Clock clock) {
    this.logs = logs;
    this.clock = clock;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String path = Routes.saved(request);
    if (path == null) {
      chain.doFilter(request, response);
      return;
    }
    ContentCachingResponseWrapper held = new ContentCachingResponseWrapper(response);
    int status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
    try {
      chain.doFilter(request, held);
      status = held.getStatus();
    } finally {
      add(request, path, status);
    }
    held.copyBodyToResponse();
  }

  // 기록에 실패해도 요청은 그대로 끝낸다. 예외 클래스 이름만 남긴다 (개발 규칙 6).
  private void add(HttpServletRequest request, String path, int status) {
    try {
      logs.add(request.getRemoteAddr(), request.getMethod(), path, status, clock.instant());
    } catch (RuntimeException e) {
      log.error("접속 기록 실패: {}", e.getClass().getName());
      ErrorReports.exception(e);
    }
  }
}
