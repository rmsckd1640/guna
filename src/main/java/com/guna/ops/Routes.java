package com.guna.ops;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 접속 기록(설계서 3.4)과 요청 횟수 제한(설계서 7)이 보는 요청. 화면 첫 접속과 보내는 요청(A-01, A-03, A-04, A-05, A-07)이다. 보내는 요청은
 * 횟수 제한이 세는 요청과 같다.
 */
final class Routes {

  /** 고를 요청. 주소의 세션 번호 자리는 {@code {id}}로 바꿔 저장한다 (R-47). */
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
              "/api/sessions/{id}/$1"),
          new Route("POST", Pattern.compile("/api/opinions"), "/api/opinions"));

  private Routes() {}

  /** 기록할 요청이면 저장할 주소, 아니면 {@code null}. */
  static String saved(HttpServletRequest request) {
    return saved(request.getMethod(), path(request));
  }

  /** 보내는 요청(A-01, A-03, A-04, A-05, A-07)인지. */
  static boolean send(HttpServletRequest request) {
    return "POST".equals(request.getMethod()) && saved(request) != null;
  }

  static String saved(String method, String path) {
    for (Route route : ROUTES) {
      Matcher matcher = route.path().matcher(path);
      if (route.method().equals(method) && matcher.matches()) {
        return matcher.replaceFirst(route.saved());
      }
    }
    return null;
  }

  // 원문 주소(getRequestURI) 대신 서블릿이 정리한 주소를 본다. ';' 뒤 값을 떼고 %xx를 풀어, 스프링이 컨트롤러를 고르는 주소와 같다.
  private static String path(HttpServletRequest request) {
    String info = request.getPathInfo();
    return info == null ? request.getServletPath() : request.getServletPath() + info;
  }
}
