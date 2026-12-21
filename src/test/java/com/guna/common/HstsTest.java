package com.guna.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

// prod의 값과 같게 켜고, 화면, API, 오류 응답에 모두 붙는지 본다. 꺼진 기본값은 ScreenTest가 본다.
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "guna.hsts.max-age=365d")
class HstsTest {

  @LocalServerPort int port;

  private final HttpClient http = HttpClient.newHttpClient();

  @ParameterizedTest
  @ValueSource(strings = {"/", "/api/health", "/api/nothing"})
  @DisplayName("HSTS를 켜면 모든 응답에 1년짜리 Strict-Transport-Security가 붙는다")
  void hsts(String path) throws Exception {
    var req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
    var res = http.send(req, HttpResponse.BodyHandlers.discarding());
    assertThat(res.headers().firstValue("Strict-Transport-Security")).hasValue("max-age=31536000");
  }
}
