package com.watersim;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication // 스프링 부트 프로그램의 시작점. 이 클래스가 있는 패키지(com.watersim) 아래를 자동으로 찾아 등록한다
public class WatersimApplication {
    public static void main(String[] args) {
        SpringApplication.run(WatersimApplication.class, args);
    }
}
