package com.watersim.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

@Configuration
public class SecurityConfig {

    // 비밀번호 암호화 도구를 스프링에 등록한다 (BCrypt 방식)
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // 어떤 주소를 누가 접근할 수 있는지, 로그인/로그아웃은 어떻게 할지 정하는 설정
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        // 로그인하지 않아도 접근 가능한 주소
                        .requestMatchers("/login", "/signup", "/error").permitAll()
                        // /admin 으로 시작하는 주소는 ADMIN 권한만 접근 가능
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        // 나머지 모든 주소(/api/** 포함)는 로그인한 사용자만 접근 가능
                        .anyRequest().authenticated()
                )
                // 로그인하지 않은 채로 접근했을 때의 처리
                //   /api/** : 로그인 화면으로 보내지 않고 401(인증 필요) 상태 코드만 돌려준다
                //             (JavaScript 가 로그인 화면 html 을 JSON 으로 읽으려다 오류가 나는 것을 막기 위해서)
                //   그 밖의 주소 : 기존대로 로그인 화면으로 이동
                // request -> ... 는 "이 요청이 /api/ 로 시작하는가?"를 판단하는 람다식이다
                .exceptionHandling(exception -> exception
                        .defaultAuthenticationEntryPointFor(
                                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                                request -> request.getRequestURI().startsWith("/api/"))
                )
                .formLogin(form -> form
                        .loginPage("/login")
                        .usernameParameter("userId")
                        .passwordParameter("password")
                        // 로그인 성공 후 이동: 관리자는 회원 관리 화면, 일반 사용자는 메인 화면
                        .successHandler((request, response, authentication) -> {
                            boolean isAdmin = authentication.getAuthorities().stream()
                                    .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
                            response.sendRedirect(isAdmin ? "/admin/members" : "/");
                        })
                        .failureUrl("/login?error")
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout")
                        .permitAll()
                );
        return http.build();
    }
}