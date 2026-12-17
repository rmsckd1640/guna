package com.guna.session;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 세션 기한.
 *
 * @param waitForB B가 쓰지 않은 세션을 지우고 링크를 닫기까지의 기간 (R-40)
 */
@ConfigurationProperties("guna.session")
public record SessionLimits(Duration waitForB) {}
