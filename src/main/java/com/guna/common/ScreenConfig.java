package com.guna.common;

import java.io.IOException;
import java.time.Duration;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * 화면 파일을 내려준다 (설계서 4장 화면 주소).
 *
 * <ul>
 *   <li>있는 파일(`robots.txt` 등)은 그대로 준다.
 *   <li>`/privacy`는 `privacy.html`을 준다.
 *   <li>`/s/{id}`는 `session.html`을 준다. `index.html`과 같은 화면이고 공유 미리보기 문구만 다르다.
 *   <li>`/api/` 아래 주소, `/fonts/` 아래 주소, 점이 들어간 파일 주소는 없으면 `404` 오류 응답이 된다.
 *   <li>그 밖의 화면 주소는 `index.html`을 준다. 화면이 주소를 보고 갈 곳을 정한다. `/`는 {@link HomeController}가 준다.
 *   <li>`/fonts/` 아래 글꼴 파일은 1년 동안 캐시하게 한다 (설계서 4.3). 폴더 이름에 판 번호가 있어 글꼴을 바꾸면 주소도 바뀐다.
 * </ul>
 */
@Configuration
public class ScreenConfig implements WebMvcConfigurer {

  @Override
  public void addResourceHandlers(ResourceHandlerRegistry registry) {
    // 모든 응답에 붙는 no-store(ResponseHeadersFilter)를 이 값으로 덮어쓴다. 파일이 없으면 덮어쓰지 않는다.
    registry
        .addResourceHandler("/fonts/**")
        .addResourceLocations("classpath:/static/fonts/")
        .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
    registry
        .addResourceHandler("/**")
        .addResourceLocations("classpath:/static/")
        .resourceChain(false)
        .addResolver(new ScreenResolver());
  }

  static class ScreenResolver extends PathResourceResolver {

    @Override
    protected Resource getResource(String path, Resource location) throws IOException {
      Resource found = super.getResource(path, location);
      if (found != null) {
        return found;
      }
      if (path.equals("privacy")) {
        return super.getResource("privacy.html", location);
      }
      if (path.startsWith("s/")) {
        return super.getResource("session.html", location);
      }
      if (path.equals("api") || path.startsWith("api/") || path.contains(".")) {
        return null;
      }
      return super.getResource("index.html", location);
    }
  }
}
