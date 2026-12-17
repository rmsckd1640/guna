package com.guna.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.TestcontainersConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

// 오류 응답은 서블릿 컨테이너의 오류 처리를 거치므로, MockMvc가 아니라 실제 서버에 요청한다.
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class ScreenTest {

  private static final String INDEX_TITLE = "<title>그랬구나</title>";
  private static final String PRIVACY_TITLE = "<title>개인정보 처리방침 · 그랬구나</title>";

  @LocalServerPort int port;

  private final HttpClient http = HttpClient.newHttpClient();

  @ParameterizedTest
  @ValueSource(strings = {"/", "/s/abc123", "/s/abc123/", "/anything", "/a/b/c"})
  @DisplayName("처음 화면, 결과 주소, 그 밖의 화면 주소는 index.html을 준다")
  void index(String path) throws Exception {
    var res = get(path);
    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(res.headers().firstValue("Content-Type"))
        .hasValueSatisfying(v -> assertThat(v).startsWith("text/html"));
    assertThat(res.body()).contains(INDEX_TITLE);
    assertCommonHeaders(res);
  }

  @Test
  @DisplayName("/privacy는 처리방침 화면을 준다")
  void privacy() throws Exception {
    var res = get("/privacy");
    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(res.body()).contains(PRIVACY_TITLE);
    assertCommonHeaders(res);
  }

  @Test
  @DisplayName("robots.txt는 /api/만 막는다")
  void robots() throws Exception {
    var res = get("/robots.txt");
    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(res.body()).isEqualTo("User-agent: *\nDisallow: /api/\n");
  }

  @ParameterizedTest
  @ValueSource(strings = {"/api/nothing", "/api", "/favicon.ico"})
  @DisplayName("API 주소와 파일 주소는 없으면 화면 대신 404 오류 응답을 준다")
  void notFound(String path) throws Exception {
    var res = get(path);
    assertThat(res.statusCode()).isEqualTo(404);
    assertThat(res.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertThat(res.body()).doesNotContain(INDEX_TITLE);
    assertCommonHeaders(res);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/s/abc123", "/s/abc123/", "/api/health", "/api/nothing"})
  @DisplayName("결과 화면과 API 응답에는 noindex를 붙인다")
  void noindex(String path) throws Exception {
    assertThat(get(path).headers().firstValue("X-Robots-Tag")).hasValue("noindex");
  }

  @ParameterizedTest
  @ValueSource(strings = {"/", "/privacy", "/anything"})
  @DisplayName("처음 화면과 처리방침에는 noindex를 붙이지 않는다")
  void indexable(String path) throws Exception {
    assertThat(get(path).headers().firstValue("X-Robots-Tag")).isEmpty();
  }

  private void assertCommonHeaders(HttpResponse<String> res) {
    var h = res.headers();
    assertThat(h.firstValue("Cache-Control")).hasValue("no-store");
    assertThat(h.firstValue("X-Content-Type-Options")).hasValue("nosniff");
    assertThat(h.firstValue("Content-Security-Policy")).hasValue("frame-ancestors 'self'");
    assertThat(h.firstValue("Referrer-Policy")).hasValue("no-referrer");
    assertThat(h.firstValue("Strict-Transport-Security")).isEmpty();
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    var req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
    return http.send(req, HttpResponse.BodyHandlers.ofString());
  }
}
