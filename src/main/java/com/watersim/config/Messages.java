package com.watersim.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

// 지금 선택된 언어(한국어/일본어)에 맞는 메시지를 꺼내 주는 도우미
//
// 사용법: messages.get("error.tank.notFound")
//         messages.get("error.tank.max", 3)      <- {0} 자리에 3 이 들어간다
//
// Service 는 오류 문구 자체가 아니라 "메시지 키"(예: error.tank.notFound)를 담은 예외를 던지고,
// 화면에 보여 주는 쪽(Controller, ApiExceptionHandler)이 이 도우미로 문구를 꺼낸다.
// 이렇게 하면 Service 가 언어를 몰라도 되고, 단위 테스트도 그대로 쓸 수 있다.
//
// 키가 메시지 파일에 없으면 받은 글자를 그대로 돌려준다 (예전에 만든 한국어 문구도 그대로 보인다)
@Component
@RequiredArgsConstructor
public class Messages {

    private final MessageSource messageSource;

    public String get(String keyOrText, Object... args) {
        if (keyOrText == null) {
            return null;
        }
        Object[] safeArgs = (args == null || args.length == 0) ? null : args;
        return messageSource.getMessage(keyOrText, safeArgs, keyOrText, LocaleContextHolder.getLocale());
    }
}
