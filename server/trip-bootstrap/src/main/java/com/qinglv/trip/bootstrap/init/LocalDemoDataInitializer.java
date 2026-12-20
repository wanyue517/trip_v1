package com.qinglv.trip.bootstrap.init;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.auth.domain.entity.AuthInvite;
import com.qinglv.trip.auth.domain.entity.SysUser;
import com.qinglv.trip.auth.domain.entity.UserPreference;
import com.qinglv.trip.auth.mapper.AuthInviteMapper;
import com.qinglv.trip.auth.mapper.SysUserMapper;
import com.qinglv.trip.auth.mapper.UserPreferenceMapper;
import com.qinglv.trip.common.util.HashUtil;
import com.qinglv.trip.common.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Slf4j
@Component
@Profile({"local", "test"})
@RequiredArgsConstructor
public class LocalDemoDataInitializer implements CommandLineRunner {

    private final SysUserMapper userMapper;
    private final UserPreferenceMapper preferenceMapper;
    private final AuthInviteMapper inviteMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        Instant now = Instant.now();
        String inviteCodeHash = HashUtil.sha256Hex("QINGLV2026");
        if (inviteMapper.selectOne(new LambdaQueryWrapper<AuthInvite>().eq(AuthInvite::getCodeHash, inviteCodeHash)) == null) {
            AuthInvite invite = new AuthInvite();
            invite.setId(IdGenerator.nextId());
            invite.setCodeHash(inviteCodeHash);
            invite.setExpiresAt(now.plus(365, ChronoUnit.DAYS));
            invite.setMaxUses(100);
            invite.setUsedCount(0);
            invite.setCreatedAt(now);
            inviteMapper.insert(invite);
        }

        if (userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, "linxia")) == null) {
            SysUser demo = new SysUser();
            demo.setId(IdGenerator.nextId());
            demo.setUsername("linxia");
            demo.setPasswordHash(passwordEncoder.encode("123456"));
            demo.setDisplayName("林夏");
            demo.setStatus("ACTIVE");
            demo.setRole("ADMIN");
            demo.setCreatedAt(now);
            demo.setUpdatedAt(now);
            userMapper.insert(demo);

            UserPreference pref = new UserPreference();
            pref.setUserId(demo.getId());
            pref.setHomeCity("武汉");
            pref.setBudgetPref("MODERATE");
            pref.setTransportPref("RAIL_FIRST");
            pref.setPacePref("RELAXED");
            pref.setInterestsJson("[\"美食\",\"大熊猫\",\"自然\"]");
            pref.setUpdatedAt(now);
            preferenceMapper.insert(pref);
            log.info("Initialized local demo user: linxia / 123456, inviteCode: QINGLV2026");
        }
    }
}
