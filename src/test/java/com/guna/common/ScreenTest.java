package com.guna.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.TestcontainersConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.stream.Collectors;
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

  private static final String INDEX_TITLE = "<title>그랬구나 - 갈등을 함께 고민해주는 AI</title>";
  private static final String SESSION_OG_DESCRIPTION =
      "<meta property=\"og:description\" content=\"상대방이 당신의 이야기를 기다리고 있어요.";
  private static final String PRIVACY_TITLE = "<title>개인정보 처리방침 · 그랬구나</title>";

  private static final String FONT_DIR = "/fonts/pretendard-1.3.9/";
  private static final String FONT_CSS = FONT_DIR + "pretendardvariable-dynamic-subset.css";

  @LocalServerPort int port;

  private final HttpClient http = HttpClient.newHttpClient();

  @ParameterizedTest
  @ValueSource(strings = {"/", "/anything", "/a/b/c"})
  @DisplayName("처음 화면과 그 밖의 화면 주소는 index.html을 준다")
  void index(String path) throws Exception {
    var res = get(path);
    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(res.headers().firstValue("Content-Type"))
        .hasValueSatisfying(v -> assertThat(v).startsWith("text/html"));
    assertThat(res.body()).contains(INDEX_TITLE);
    assertCommonHeaders(res);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/s/abc123", "/s/abc123/"})
  @DisplayName("두 사람의 링크는 받는 사람에게 맞춘 미리보기를 주고, 주소의 세션 번호를 넣지 않는다")
  void session(String path) throws Exception {
    var res = get(path);
    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(res.headers().firstValue("Content-Type"))
        .hasValueSatisfying(v -> assertThat(v).startsWith("text/html"));
    assertThat(res.body()).contains(SESSION_OG_DESCRIPTION).doesNotContain(INDEX_TITLE, "abc123");
    assertCommonHeaders(res);
  }

  @Test
  @DisplayName("두 사람의 링크와 처음 화면은 제목과 미리보기만 다르다")
  void sameScreen() throws Exception {
    assertThat(screenOnly(get("/s/abc123").body())).isEqualTo(screenOnly(get("/").body()));
  }

  @Test
  @DisplayName("미리보기 그림은 화면에 적은 주소에 있다")
  void shareImage() throws Exception {
    assertThat(get("/").body()).contains("content=\"https://guna.kr/share.png\"");
    var res = get("/share.png");
    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(res.headers().firstValue("Content-Type")).hasValue("image/png");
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

  @ParameterizedTest
  @ValueSource(strings = {"/", "/privacy"})
  @DisplayName("화면은 글꼴을 외부 주소가 아니라 우리 서버에서 불러온다")
  void fontFromOwnServer(String path) throws Exception {
    var body = get(path).body();
    assertThat(body).contains("href=\"" + FONT_CSS + "\"");
    assertThat(body).doesNotContain("jsdelivr");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {FONT_CSS, FONT_DIR + "woff2-dynamic-subset/PretendardVariable.subset.0.woff2"})
  @DisplayName("글꼴 파일은 1년 동안 캐시하게 하고, 다른 공통 헤더는 그대로 붙인다")
  void fontCached(String path) throws Exception {
    var res = get(path);
    assertThat(res.statusCode()).isEqualTo(200);
    var h = res.headers();
    assertThat(h.firstValue("Cache-Control")).hasValue("max-age=31536000, public, immutable");
    assertThat(h.firstValue("X-Content-Type-Options")).hasValue("nosniff");
    assertThat(h.firstValue("Content-Security-Policy")).hasValue(ResponseHeadersFilter.CSP);
    assertThat(h.firstValue("Referrer-Policy")).hasValue("no-referrer");
  }

  @ParameterizedTest
  @ValueSource(strings = {FONT_DIR + "nothing.woff2", "/fonts/abc"})
  @DisplayName("없는 글꼴 주소는 점이 없어도 화면 대신 캐시하지 않는 404 오류 응답을 준다")
  void fontNotFound(String path) throws Exception {
    var res = get(path);
    assertThat(res.statusCode()).isEqualTo(404);
    assertThat(res.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertCommonHeaders(res);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/", "/s/abc123", "/privacy"})
  @DisplayName("화면에는 인라인 스크립트, 스타일, 이벤트 속성이 없다 (CSP 전체를 켤 수 있게)")
  void noInline(String path) throws Exception {
    var body = get(path).body();
    assertThat(body).doesNotContain("<style").doesNotContain("style=");
    // src 없는 <script>는 속성이 붙어 있어도(type="module" 등) 인라인 스크립트다.
    assertThat(body).doesNotContainPattern("<script(?![^>]*\\ssrc=)");
    assertThat(body).doesNotContainPattern("\\son[a-z]+=");
    assertThat(body).doesNotContain("data:").doesNotContain("javascript:");
  }

  @ParameterizedTest
  @ValueSource(strings = {"/index.js", "/privacy.js"})
  @DisplayName("화면 스크립트는 style을 다루지 않는다 (CSP가 style 속성을 막으므로 클래스를 쓴다)")
  void noInlineStyleFromScript(String path) throws Exception {
    assertThat(get(path).body()).doesNotContain("style");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/index.js:text/javascript",
        "/index.css:text/css",
        "/privacy.js:text/javascript",
        "/privacy.css:text/css",
        "/favicon.svg:image/svg+xml"
      })
  @DisplayName("화면의 스크립트, 스타일, 아이콘 파일은 캐시하지 않고 공통 헤더를 붙여 준다")
  void screenFiles(String pathAndType) throws Exception {
    var parts = pathAndType.split(":");
    var res = get(parts[0]);
    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(res.headers().firstValue("Content-Type"))
        .hasValueSatisfying(v -> assertThat(v).startsWith(parts[1]));
    assertCommonHeaders(res);
  }

  /** 제목, 미리보기, 주석 줄을 뺀 나머지. */
  private static String screenOnly(String html) {
    return html.lines()
        .filter(l -> !l.matches("<(title|link rel=\"canonical\"|!--).*"))
        .filter(l -> !l.matches("<meta (property=\"og:|name=\"(description|robots|twitter:)).*"))
        .collect(Collectors.joining("\n"));
  }

  private void assertCommonHeaders(HttpResponse<String> res) {
    var h = res.headers();
    assertThat(h.firstValue("Cache-Control")).hasValue("no-store");
    assertThat(h.firstValue("X-Content-Type-Options")).hasValue("nosniff");
    assertThat(h.firstValue("Content-Security-Policy")).hasValue(ResponseHeadersFilter.CSP);
    assertThat(h.firstValue("Referrer-Policy")).hasValue("no-referrer");
    assertThat(h.firstValue("Strict-Transport-Security")).isEmpty();
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    var req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
    return http.send(req, HttpResponse.BodyHandlers.ofString());
  }
}
