package com.qinglv.trip.bootstrap.init;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.auth.domain.entity.AuthInvite;
import com.qinglv.trip.auth.mapper.AuthInviteMapper;
import com.qinglv.trip.common.util.HashUtil;
import com.qinglv.trip.common.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Safely seeds an initial invite code in any profile (including MySQL prod)
 * when BOOTSTRAP_INVITE_CODE (or trip.auth.bootstrap-invite-code) is configured.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BootstrapInviteInitializer implements CommandLineRunner {

    private final AuthInviteMapper inviteMapper;

    @Value("${trip.auth.bootstrap-invite-code:${BOOTSTRAP_INVITE_CODE:}}")
    private String bootstrapInviteCode;

    @Override
    public void run(String... args) {
        if (bootstrapInviteCode == null || bootstrapInviteCode.isBlank()) {
            return;
        }
        String code = bootstrapInviteCode.trim();
        String hash = HashUtil.sha256Hex(code);
        if (inviteMapper.selectOne(new LambdaQueryWrapper<AuthInvite>().eq(AuthInvite::getCodeHash, hash)) != null) {
            return;
        }
        Instant now = Instant.now();
        AuthInvite invite = new AuthInvite();
        invite.setId(IdGenerator.nextId());
        invite.setCodeHash(hash);
        invite.setExpiresAt(now.plus(365, ChronoUnit.DAYS));
        invite.setMaxUses(100);
        invite.setUsedCount(0);
        invite.setCreatedAt(now);
        inviteMapper.insert(invite);
        log.info("Initialized bootstrap invite code from environment configuration");
    }
}
