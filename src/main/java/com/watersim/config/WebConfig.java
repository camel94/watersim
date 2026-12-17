package com.watersim.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;
import org.springframework.web.servlet.i18n.LocaleChangeInterceptor;

import java.time.Duration;
import java.util.Locale;

// 화면 언어(한국어/일본어) 설정
//
// 동작 방식
//  1) 화면 위쪽의 [한국어] [日本語] 버튼은 현재 주소 뒤에 ?lang=ko 또는 ?lang=ja 를 붙여 이동한다
//  2) LocaleChangeInterceptor 가 요청마다 lang 값을 확인해서, 있으면 선택한 언어로 바꾼다
//  3) CookieLocaleResolver 가 선택한 언어를 "lang" 쿠키에 저장한다
//     -> 다른 화면으로 이동하거나 로그인/로그아웃을 해도 선택한 언어가 유지된다
//  4) 쿠키가 없는 처음 접속에서는 한국어로 시작한다 (브라우저 언어 설정은 보지 않는다)
@Configuration
public class WebConfig implements WebMvcConfigurer {

    // 빈 이름이 반드시 localeResolver 이어야 스프링이 언어 선택기로 인식한다
    @Bean
    public LocaleResolver localeResolver() {
        CookieLocaleResolver resolver = new CookieLocaleResolver("lang");
        resolver.setDefaultLocale(Locale.KOREAN);
        resolver.setCookieMaxAge(Duration.ofDays(365)); // 1년 동안 기억한다
        return resolver;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        LocaleChangeInterceptor interceptor = new LocaleChangeInterceptor();
        interceptor.setParamName("lang");        // ?lang=ja
        interceptor.setIgnoreInvalidLocale(true); // 이상한 값이 와도 오류 대신 무시한다
        registry.addInterceptor(interceptor);
    }
}
