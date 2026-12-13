package com.qinglv.trip.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.auth.convert.UserConvert;
import com.qinglv.trip.auth.domain.entity.AuthInvite;
import com.qinglv.trip.auth.domain.entity.AuthSession;
import com.qinglv.trip.auth.domain.entity.SysUser;
import com.qinglv.trip.auth.domain.entity.UserPreference;
import com.qinglv.trip.auth.dto.LoginRequest;
import com.qinglv.trip.auth.dto.RefreshTokenRequest;
import com.qinglv.trip.auth.dto.RegisterRequest;
import com.qinglv.trip.auth.mapper.AuthInviteMapper;
import com.qinglv.trip.auth.mapper.AuthSessionMapper;
import com.qinglv.trip.auth.mapper.SysUserMapper;
import com.qinglv.trip.auth.mapper.UserPreferenceMapper;
import com.qinglv.trip.auth.vo.AuthTokenVO;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.HashUtil;
import com.qinglv.trip.common.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper userMapper;
    private final UserPreferenceMapper preferenceMapper;
    private final AuthInviteMapper inviteMapper;
    private final AuthSessionMapper sessionMapper;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final UserConvert userConvert;

    @Transactional
    public AuthTokenVO register(RegisterRequest request) {
        String codeHash = HashUtil.sha256Hex(request.getInviteCode().trim());
        AuthInvite invite = inviteMapper.selectOne(new LambdaQueryWrapper<AuthInvite>()
                .eq(AuthInvite::getCodeHash, codeHash));
        if (invite == null || invite.getRevokedAt() != null
                || invite.getExpiresAt().isBefore(Instant.now())
                || invite.getUsedCount() >= invite.getMaxUses()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "邀请码无效或已过期");
        }

        SysUser existing = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, request.getUsername().trim()));
        if (existing != null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该用户名已被使用");
        }

        Instant now = Instant.now();
        SysUser user = new SysUser();
        user.setId(IdGenerator.nextId());
        user.setUsername(request.getUsername().trim());
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setDisplayName(request.getDisplayName() != null && !request.getDisplayName().isBlank()
                ? request.getDisplayName().trim() : user.getUsername());
        user.setStatus("ACTIVE");
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userMapper.insert(user);

        UserPreference pref = new UserPreference();
        pref.setUserId(user.getId());
        pref.setHomeCity("武汉");
        pref.setBudgetPref("MODERATE");
        pref.setTransportPref("RAIL_FIRST");
        pref.setPacePref("RELAXED");
        pref.setInterestsJson("[\"美食\",\"自然\"]");
        pref.setUpdatedAt(now);
        preferenceMapper.insert(pref);

        invite.setUsedCount(invite.getUsedCount() + 1);
        inviteMapper.updateById(invite);

        return createSessionResponse(user, pref, UUID.randomUUID().toString());
    }

    @Transactional
    public AuthTokenVO login(LoginRequest request) {
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, request.getUsername().trim()));
        if (user == null || !"ACTIVE".equals(user.getStatus())
                || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户名或密码不正确");
        }
        UserPreference pref = preferenceMapper.selectById(user.getId());
        return createSessionResponse(user, pref, UUID.randomUUID().toString());
    }

    @Transactional
    public AuthTokenVO refresh(RefreshTokenRequest request) {
        String hash = HashUtil.sha256Hex(request.getRefreshToken().trim());
        AuthSession session = sessionMapper.selectOne(new LambdaQueryWrapper<AuthSession>()
                .eq(AuthSession::getRefreshHash, hash));
        if (session == null || session.getRevokedAt() != null || session.getExpiresAt().isBefore(Instant.now())) {
            throw new BizException(ErrorCode.TOKEN_EXPIRED, "刷新令牌无效或已过期，请重新登录");
        }

        session.setRevokedAt(Instant.now());
        sessionMapper.updateById(session);

        SysUser user = userMapper.selectById(session.getUserId());
        if (user == null || !"ACTIVE".equals(user.getStatus())) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        UserPreference pref = preferenceMapper.selectById(user.getId());
        return createSessionResponse(user, pref, session.getFamilyId());
    }

    @Transactional
    public void logout(Long userId) {
        Instant now = Instant.now();
        AuthSession update = new AuthSession();
        update.setRevokedAt(now);
        sessionMapper.update(update, new LambdaQueryWrapper<AuthSession>()
                .eq(AuthSession::getUserId, userId)
                .isNull(AuthSession::getRevokedAt));
    }

    private AuthTokenVO createSessionResponse(SysUser user, UserPreference pref, String familyId) {
        String accessToken = tokenService.issueAccessToken(user.getId(), user.getUsername(), user.getDisplayName());
        String refreshToken = tokenService.generateOpaqueRefreshToken();
        Instant now = Instant.now();

        AuthSession session = new AuthSession();
        session.setId(IdGenerator.nextId());
        session.setUserId(user.getId());
        session.setRefreshHash(HashUtil.sha256Hex(refreshToken));
        session.setFamilyId(familyId);
        session.setExpiresAt(now.plus(30, ChronoUnit.DAYS));
        session.setCreatedAt(now);
        sessionMapper.insert(session);

        return AuthTokenVO.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .expiresInSeconds(tokenService.getAccessTokenTtlSeconds())
                .user(userConvert.toProfileVO(user, pref))
                .build();
    }
}
