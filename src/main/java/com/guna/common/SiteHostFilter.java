package com.guna.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 대표 주소가 아닌 주소({@code guna.fly.dev}, {@code www.guna.kr})로 들어오면 같은 경로와 쿼리로 대표 주소에 넘긴다 (설계서 4.3).
 * 링크가 한 주소로 모이게 하려는 것이다. {@code 308}이라 POST도 본문째 다시 보낸다.
 *
 * <p>가장 먼저 돌아서, 넘기는 요청은 접속 기록과 요청 횟수에 세지 않는다. 호스팅의 상태 확인이 어느 주소로 오든 끊기지 않도록 {@code /api/health}는
 * 넘기지 않는다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SiteHostFilter extends OncePerRequestFilter {

  private final SiteHost site;

  public SiteHostFilter(SiteHost site) {
    this.site = site;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return site.redirectFrom().isEmpty() || "/api/health".equals(request.getRequestURI());
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (!site.redirectFrom().contains(request.getServerName().toLowerCase())) {
      chain.doFilter(request, response);
      return;
    }
    String query = request.getQueryString();
    String target =
        "https://" + site.host() + request.getRequestURI() + (query == null ? "" : "?" + query);
    response.setStatus(HttpStatus.PERMANENT_REDIRECT.value());
    response.setHeader(HttpHeaders.LOCATION, target);
  }
}
