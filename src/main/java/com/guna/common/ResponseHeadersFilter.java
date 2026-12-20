package com.guna.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 모든 응답(화면, API, 오류)에 설계서 4.3의 헤더를 붙인다. 응답을 만들기 전에 붙이므로 오류 응답에도 남는다.
 *
 * <p>HSTS는 prod에서만 붙인다({@link HstsProperties}). 호스팅이 HTTP를 HTTPS로 넘기므로 요청이 HTTPS인지 따로 보지 않는다. 브라우저는
 * HTTP로 받은 HSTS를 무시한다. 다른 필터가 바로 답하는 경우(요청 횟수 제한 429, 64KB 초과 413)에도 붙도록 대표 주소로 넘기는 필터({@link
 * SiteHostFilter}) 다음, 다른 필터보다 먼저 돈다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class ResponseHeadersFilter extends OncePerRequestFilter {

  /** 화면은 우리 서버의 파일만 쓴다. 인라인 스크립트·스타일과 다른 사이트의 틀 안에 넣기를 막는다. */
  static final String CSP =
      "default-src 'self'; base-uri 'none'; form-action 'self'; frame-ancestors 'self'";

  private final String hsts;

  public ResponseHeadersFilter(HstsProperties hsts) {
    this.hsts = hsts.headerValue();
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    response.setHeader("X-Content-Type-Options", "nosniff");
    response.setHeader("Content-Security-Policy", CSP);
    response.setHeader("Referrer-Policy", "no-referrer");
    if (hsts != null) {
      response.setHeader("Strict-Transport-Security", hsts);
    }
    String path = request.getRequestURI();
    if (path.startsWith("/s/") || path.startsWith("/api/")) {
      response.setHeader("X-Robots-Tag", "noindex");
    }
    chain.doFilter(request, response);
  }
}
