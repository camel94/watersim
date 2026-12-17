package com.watersim.security;

import com.watersim.dto.MemberDTO;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

// 로그인한 사용자 정보를 Spring Security 가 이해하는 모양(UserDetails)으로 감싼 클래스
// 우리 MemberDTO 를 안에 들고 있다가, Security 가 물어보면 필요한 값을 꺼내 준다
public class CustomUserDetails implements UserDetails {

    @Getter // getMember() 를 만들어 준다. 나중에 Controller 에서 로그인한 회원 정보를 꺼낼 때 사용
    private final MemberDTO member;

    public CustomUserDetails(MemberDTO member) {
        this.member = member;
    }

    // 권한 : DB의 role(USER/ADMIN) 앞에 "ROLE_" 을 붙인 이름을 사용한다
    // 이 규칙 때문에 SecurityConfig 의 hasRole("ADMIN") 이 ROLE_ADMIN 과 연결된다
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + member.getRole()));
    }

    @Override
    public String getPassword() {
        return member.getPassword(); // DB에 저장된 암호화된 비밀번호
    }

    @Override
    public String getUsername() {
        return member.getUserId(); // 로그인 아이디
    }

    // 비활성화된 회원(enabled=false)은 로그인할 수 없게 된다
    @Override
    public boolean isEnabled() {
        return member.getEnabled();
    }
}