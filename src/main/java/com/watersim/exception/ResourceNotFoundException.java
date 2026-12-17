package com.watersim.exception;

// "없는 데이터이거나, 내 것이 아니라서 접근할 수 없다"는 뜻의 예외
// IllegalArgumentException 을 상속했기 때문에, 이 예외를 IllegalArgumentException 으로 잡는 기존 코드(물탱크 화면 등)도
// 그대로 동작한다. API 쪽에서는 이 예외만 따로 골라서 404 로 응답한다
public class ResourceNotFoundException extends IllegalArgumentException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
