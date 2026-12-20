package com.guna.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.guna.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

// 테스트 클라이언트는 Host 머리글을 바꿀 수 없어서, 127.0.0.1을 넘길 주소로 두고 localhost를 대표 주소로 들어온 요청으로 본다.
@Import(TestcontainersConfiguration.class)
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {"guna.site.host=guna.kr", "guna.site.redirect-from=127.0.0.1"})
class SiteHostTest {

  @LocalServerPort int port;

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  @DisplayName("다른 주소로 들어오면 같은 경로와 쿼리로 대표 주소에 308로 넘긴다")
  void redirectsToSiteHost() throws Exception {
    var res = send("127.0.0.1", "/s/abc?x=1", "GET");
    assertThat(res.statusCode()).isEqualTo(308);
    assertThat(res.headers().firstValue("Location")).hasValue("https://guna.kr/s/abc?x=1");
  }

  @Test
  @DisplayName("POST도 308로 넘겨 본문째 다시 보내게 한다")
  void redirectsPost() throws Exception {
    var res = send("127.0.0.1", "/api/sessions", "POST");
    assertThat(res.statusCode()).isEqualTo(308);
    assertThat(res.headers().firstValue("Location")).hasValue("https://guna.kr/api/sessions");
  }

  @Test
  @DisplayName("대표 주소로 들어온 요청과 상태 확인은 넘기지 않는다")
  void keepsSiteHostAndHealth() throws Exception {
    assertThat(send("localhost", "/", "GET").statusCode()).isEqualTo(200);
    assertThat(send("127.0.0.1", "/api/health", "GET").statusCode()).isEqualTo(200);
  }

  @Test
  @DisplayName("넘길 주소가 있는데 대표 주소가 없으면 설정을 받지 않는다")
  void requiresHost() {
    assertThatThrownBy(() -> new SiteHost(" ", List.of("guna.fly.dev")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(new SiteHost(null, null).redirectFrom()).isEmpty();
  }

  private HttpResponse<Void> send(String host, String path, String method) throws Exception {
    var req =
        HttpRequest.newBuilder(URI.create("http://" + host + ":" + port + path))
            .header("Content-Type", "application/json")
            .method(method, HttpRequest.BodyPublishers.ofString("{}"))
            .build();
    return http.send(req, HttpResponse.BodyHandlers.discarding());
  }
}
