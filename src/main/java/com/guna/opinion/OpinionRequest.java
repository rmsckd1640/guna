package com.guna.opinion;

/**
 * A-07 요청.
 *
 * @param text 의견. 500자까지 받는다 (R-08)
 */
public record OpinionRequest(String text) {}
