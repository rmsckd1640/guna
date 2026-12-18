package com.guna.common;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * {@code /}에 {@code index.html}을 바로 준다. 다른 화면 주소는 {@link ScreenConfig}가 준다.
 *
 * <p>이것이 없으면 부트의 시작 화면 처리가 {@code index.html}로 forward한다. Tomcat은 forward가 끝나면 응답을 바로 닫으므로, 접속 기록
 * 필터({@code AccessLogFilter})가 기록을 넣기 전에 응답이 나가 버린다.
 */
@Controller
public class HomeController {

  private static final Resource INDEX = new ClassPathResource("static/index.html");
  private static final MediaType HTML = MediaType.parseMediaType("text/html;charset=UTF-8");

  @GetMapping("/")
  ResponseEntity<Resource> home() {
    return ResponseEntity.ok().contentType(HTML).body(INDEX);
  }
}
