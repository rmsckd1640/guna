package com.guna.common;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 예약 작업(설계서 6장)을 켠다. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfig {}
