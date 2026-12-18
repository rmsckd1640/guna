package com.guna.ops;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 접속 기록을 남긴다 (R-43, R-47, 설계서 3.4). 화면 첫 접속과 보내는 요청(A-01, A-03, A-04, A-05)만 남긴다. 상태 조회(A-02)와
 * {@code /api/health}는 자주 와서 남기지 않는다.
 *
 * <p>본문 크기 필터보다 바깥에서 돌아, 막힌 요청({@code 413})도 응답 코드와 함께 남긴다. IP는 {@code getRemoteAddr()}만 읽는다. 프록시
 * 뒤에서 실제 IP로 바꾸는 일은 부트 설정({@code server.forward-headers-strategy})에 맡긴다 (D-2).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class AccessLogFilter extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(AccessLogFilter.class);

  /** 남길 요청. 주소의 세션 번호 자리는 {@code {id}}로 바꿔 저장한다. */
  private record Route(String method, Pattern path, String saved) {}

  private static final List<Route> ROUTES =
      List.of(
          new Route("GET", Pattern.compile("/"), "/"),
          new Route("GET", Pattern.compile("/privacy"), "/privacy"),
          new Route("GET", Pattern.compile("/s/[^/]+/?"), "/s/{id}"),
          new Route("POST", Pattern.compile("/api/sessions"), "/api/sessions"),
          new Route(
              "POST",
              Pattern.compile("/api/sessions/[^/]+/(b|retry|feedback)"),
              "/api/sessions/{id}/$1"));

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
    // 원문 주소(getRequestURI) 대신 서블릿이 정리한 주소를 본다. ';' 뒤 값을 떼고 %xx를 풀어, 스프링이 컨트롤러를 고르는 주소와 같다.
    String path = saved(request.getMethod(), path(request));
    if (path == null) {
      chain.doFilter(request, response);
      return;
    }
    int status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
    try {
      chain.doFilter(request, response);
      status = response.getStatus();
      if (status < 400 && "GET".equals(request.getMethod())) {
        // 화면은 DB가 필요 없으므로 먼저 내보내, DB가 늦어도 늦게 뜨지 않게 한다. 화면 파일은 길이가 정해져 있다.
        // API(JSON)는 길이가 정해지기 전이라 내보내면 길이 없이 나뉘어 가고 끝은 결국 기록 뒤에 간다. 그래서 내보내지 않는다.
        // 오류 응답은 오류 화면이 뒤이어 쓸 수 있어 내보내지 않는다.
        response.flushBuffer();
      }
    } finally {
      add(request, path, status);
    }
  }

  private static String path(HttpServletRequest request) {
    String info = request.getPathInfo();
    return info == null ? request.getServletPath() : request.getServletPath() + info;
  }

  /** 남길 요청이면 저장할 주소, 아니면 {@code null}. */
  static String saved(String method, String uri) {
    for (Route route : ROUTES) {
      Matcher matcher = route.path().matcher(uri);
      if (route.method().equals(method) && matcher.matches()) {
        return matcher.replaceFirst(route.saved());
      }
    }
    return null;
  }

  // 기록에 실패해도 요청은 그대로 끝낸다. 예외 클래스 이름만 남긴다 (개발 규칙 6).
  private void add(HttpServletRequest request, String path, int status) {
    try {
      logs.add(request.getRemoteAddr(), request.getMethod(), path, status, clock.instant());
    } catch (RuntimeException e) {
      log.error("접속 기록 실패: {}", e.getClass().getName());
    }
  }
}
