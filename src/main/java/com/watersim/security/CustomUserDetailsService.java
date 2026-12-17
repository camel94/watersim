package com.watersim.security;

import com.watersim.dto.MemberDTO;
import com.watersim.service.MemberService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

// 로그인 버튼을 누르면 Spring Security 가 이 클래스의 loadUserByUsername() 을 호출한다
// "이 아이디의 회원 정보를 DB에서 찾아서 줘" 라는 요청이다.
// 비밀번호 비교는 Security 가 알아서 한다 (우리는 회원 정보만 찾아서 넘겨주면 된다)
@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final MemberService memberService;

    @Override
    public UserDetails loadUserByUsername(String userId) throws UsernameNotFoundException {
        MemberDTO member = memberService.findByUserId(userId);

        // 아이디가 없으면 예외를 던진다 -> 로그인 실패 처리됨
        if (member == null) {
            throw new UsernameNotFoundException("존재하지 않는 아이디입니다: " + userId);
        }
        return new CustomUserDetails(member);
    }
}
