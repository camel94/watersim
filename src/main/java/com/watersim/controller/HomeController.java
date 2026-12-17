package com.watersim.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

// 메인 주소(/)로 들어오면 내 물탱크 목록으로 이동시킨다
// (2단계의 임시 메인 화면 index.html 은 더 이상 쓰지 않으므로 삭제한다)
@Controller
public class HomeController {

    @GetMapping("/")
    public String home() {
        return "redirect:/tanks";
    }
}
