package com.guna.common;

import java.io.IOException;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * 화면 파일을 내려준다 (설계서 4장 화면 주소).
 *
 * <ul>
 *   <li>있는 파일(`robots.txt` 등)은 그대로 준다.
 *   <li>`/privacy`는 `privacy.html`을 준다.
 *   <li>`/api/` 아래 주소와 점이 들어간 파일 주소는 없으면 `404` 오류 응답이 된다.
 *   <li>그 밖의 화면 주소(`/`, `/s/{id}` 포함)는 `index.html`을 준다. 화면이 주소를 보고 갈 곳을 정한다.
 * </ul>
 */
@Configuration
public class ScreenConfig implements WebMvcConfigurer {

  @Override
  public void addResourceHandlers(ResourceHandlerRegistry registry) {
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
      if (path.equals("api") || path.startsWith("api/") || path.contains(".")) {
        return null;
      }
      return super.getResource("index.html", location);
    }
  }
}
