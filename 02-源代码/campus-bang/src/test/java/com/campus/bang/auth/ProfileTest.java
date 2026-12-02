package com.campus.bang.auth;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.auth.dto.ProfileBody;
import com.campus.bang.common.BizException;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProfileTest {

    private final UserMapper mapper = mock(UserMapper.class);
    private final AuthService service = new AuthService(mapper, new BCryptPasswordEncoder(),
            mock(com.campus.bang.guard.LoginGuard.class),
            mock(com.campus.bang.guard.RateLimiter.class),
            mock(com.campus.bang.media.MediaService.class));

    @Test
    void onlyProfileFieldsAreWritten() {
        User current = new User();
        current.setId(7L);
        current.setNickName("旧名");
        when(mapper.selectById(7L)).thenReturn(current);

        SaSession session = mock(SaSession.class);
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            auth.when(StpUtil::getSession).thenReturn(session);

            service.updateProfile(body("新名", (short) 0));

            ArgumentCaptor<User> captured = ArgumentCaptor.forClass(User.class);
            verify(mapper).updateById(captured.capture());
            User written = captured.getValue();
            assertEquals("新名", written.getNickName());
            assertEquals("计算机学院", written.getCampusDept());
            assertEquals("换了个简介", written.getBio());
            assertEquals((short) 0, written.getSmartAssist());
            assertEquals(7L, written.getId());
            // 越权字段一律不写
            assertNull(written.getUserName(), "账号不应被修改");
            assertNull(written.getRole(), "角色不应被修改");
            assertNull(written.getAuthStatus(), "认证状态不应被修改");
            assertNull(written.getPassword(), "密码不应被修改");
            verify(session).set("nick", "新名");
        }
    }

    @Test
    void rejectsInvalidSmartAssistValue() {
        User current = new User();
        current.setId(7L);
        when(mapper.selectById(7L)).thenReturn(current);
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            auth.when(StpUtil::getSession).thenReturn(mock(SaSession.class));

            BizException e = assertThrows(BizException.class,
                    () -> service.updateProfile(body("新名", (short) 2)));
            assertEquals(1001, e.getCode());
            verify(mapper, never()).updateById(any(User.class));
        }
    }

    @Test
    void keepsSmartAssistWhenOmitted() {
        User current = new User();
        current.setId(7L);
        current.setSmartAssist((short) 1);
        when(mapper.selectById(7L)).thenReturn(current);
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            auth.when(StpUtil::getSession).thenReturn(mock(SaSession.class));

            service.updateProfile(body("新名", null));

            ArgumentCaptor<User> captured = ArgumentCaptor.forClass(User.class);
            verify(mapper).updateById(captured.capture());
            assertNull(captured.getValue().getSmartAssist(), "未传开关时不应改动");
        }
    }

    @Test
    void validatesNicknameAndFieldLimits() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            ProfileBody blank = new ProfileBody();
            blank.setNickName("   ");
            assertEquals(Set.of("nickName"), invalid(factory, blank));

            ProfileBody longNick = body("名".repeat(31), null);
            assertEquals(Set.of("nickName"), invalid(factory, longNick));

            ProfileBody longBio = body("正常", null);
            longBio.setBio("字".repeat(201));
            assertEquals(Set.of("bio"), invalid(factory, longBio));

            ProfileBody badGrade = body("正常", null);
            badGrade.setGrade((short) 1000);
            assertEquals(Set.of("grade"), invalid(factory, badGrade));

            ProfileBody good = body("正常", (short) 1);
            good.setGrade((short) 2022);
            assertTrue(factory.getValidator().validate(good).isEmpty());
        }
    }

    private static ProfileBody body(String nick, Short smartAssist) {
        ProfileBody b = new ProfileBody();
        b.setNickName(nick);
        b.setCampusDept("计算机学院");
        b.setBio("换了个简介");
        b.setSmartAssist(smartAssist);
        return b;
    }

    private static Set<String> invalid(jakarta.validation.ValidatorFactory factory, ProfileBody body) {
        return factory.getValidator().validate(body).stream()
                .map(v -> v.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }
}
