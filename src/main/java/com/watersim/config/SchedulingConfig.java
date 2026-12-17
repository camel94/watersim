package com.watersim.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// @EnableScheduling : 프로그램 전체에서 @Scheduled 가 붙은 메서드를 자동으로 실행하도록 켠다
// 이 줄이 없으면 @Scheduled 를 붙여도 아무 일도 일어나지 않는다
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
