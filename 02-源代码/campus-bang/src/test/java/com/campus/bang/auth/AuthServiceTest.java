package com.campus.bang.auth;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.campus.bang.auth.dto.RegisterBody;
import com.campus.bang.common.BizException;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AuthServiceTest {
    @Test
    void registersWithOnlyAccountNicknameAndPassword() {
        RegisterBody body = body();
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertTrue(factory.getValidator().validate(body).isEmpty());
        }
        assertThrows(NoSuchFieldException.class,
                () -> RegisterBody.class.getDeclaredField("inviteCode"));

        UserMapper mapper = mock(UserMapper.class);
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        when(mapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        doAnswer(invocation -> {
            User user = invocation.getArgument(0);
            assertTrue(encoder.matches(body.getPassword(), user.getPassword()));
            assertNotEquals(body.getPassword(), user.getPassword());
            assertEquals((short) 0, user.getRole());
            assertEquals((short) 1, user.getStatus());
            assertNull(user.getEmail());
            user.setId(42L);
            return 1;
        }).when(mapper).insert(any(User.class));

        assertEquals(42L, newService(mapper, encoder).register(body));
        verify(mapper).insert(any(User.class));
    }

    /** 登录守卫与限流在单测里用空壳：这里测的是注册与密码，不是锁定策略 */
    private static AuthService newService(UserMapper mapper, BCryptPasswordEncoder encoder) {
        return new AuthService(mapper, encoder,
                mock(com.campus.bang.guard.LoginGuard.class),
                mock(com.campus.bang.guard.RateLimiter.class),
                mock(com.campus.bang.media.MediaService.class));
    }

    @Test
    void duplicateAccountIsRejectedWithoutInsertingAnotherUser() {
        UserMapper mapper = mock(UserMapper.class);
        when(mapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        AuthService service = newService(mapper, new BCryptPasswordEncoder());
        assertThrows(BizException.class, () -> service.register(body()));
        verify(mapper, never()).insert(any(User.class));
    }

    @Test
    void concurrentDuplicateKeyBecomesBusinessErrorNotServerError() {
        UserMapper mapper = mock(UserMapper.class);
        when(mapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        when(mapper.insert(any(User.class))).thenThrow(new DuplicateKeyException("uk_sys_user_name"));
        AuthService service = newService(mapper, new BCryptPasswordEncoder());

        BizException e = assertThrows(BizException.class, () -> service.register(body()));
        assertEquals(2001, e.getCode(), "并发注册撞唯一索引应返回 2001，而不是 5000");
    }

    @Test
    void rejectsMalformedEmailAndOverlongDept() {
        RegisterBody badEmail = body();
        badEmail.setEmail("not-an-email");
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertEquals(Set.of("email"), invalidFields(factory, badEmail));
        }

        RegisterBody longDept = body();
        longDept.setCampusDept("院".repeat(65));
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertEquals(Set.of("campusDept"), invalidFields(factory, longDept));
        }

        RegisterBody goodEmail = body();
        goodEmail.setEmail("student@campus.edu.cn");
        goodEmail.setCampusDept("计算机学院");
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertTrue(factory.getValidator().validate(goodEmail).isEmpty());
        }
    }

    private static Set<String> invalidFields(jakarta.validation.ValidatorFactory factory, RegisterBody body) {
        return factory.getValidator().validate(body).stream()
                .map(v -> v.getPropertyPath().toString())
                .collect(java.util.stream.Collectors.toSet());
    }

    private RegisterBody body() {
        RegisterBody body = new RegisterBody();
        body.setUserName("test2026");
        body.setNickName("测试同学");
        body.setPassword("abc\"DEF123");
        return body;
    }
}
