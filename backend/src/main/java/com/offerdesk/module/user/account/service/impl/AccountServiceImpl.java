package com.offerdesk.module.user.account.service.impl;

import com.offerdesk.module.user.account.service.AccountService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.module.user.account.domain.dto.DeleteAccountRequest;
import com.offerdesk.module.user.account.domain.dto.DeletionStepUpRequest;
import com.offerdesk.module.user.account.domain.entity.DeletionRequestEntity;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.mapper.DeletionMapper;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.auth.security.JwtService;
import com.offerdesk.module.user.auth.security.TokenStore;
import com.offerdesk.module.user.auth.service.AuthService;
import com.offerdesk.module.user.account.domain.vo.DeletionStatusVO;
import com.offerdesk.module.user.account.domain.vo.DeletionStepUpVO;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import com.offerdesk.module.user.account.service.PurgeService;

import com.offerdesk.common.util.UserTime;
/**
 * 账号注销：提交后立即物理删除账号与业务数据，不再保留 7 天冷静期。
 *
 * <p>删除仍复用 purge_user 存储过程：先写入一张已到期的 PURGE_QUEUED 工单，
 * 由过程完成业务数据删除、导出记录脱敏和注销工单归档；随后撤销全部 refresh_token。
 * 旧 access_token 由认证拦截器按用户是否仍存在来拒绝。</p>
 */
@Service
public class AccountServiceImpl implements AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);
    private static final String CONFIRM_TEXT = "确认注销";

    private final DeletionMapper deletionMapper;
    private final UserMapper userMapper;
    private final PurgeService purgeService;
    private final TokenStore tokenStore;
    private final AuthService authService;
    private final JwtService jwtService;
    private final RateLimitService rateLimitService;
    private final TransactionTemplate transactionTemplate;

    public AccountServiceImpl(DeletionMapper deletionMapper, UserMapper userMapper,
            PurgeService purgeService, TokenStore tokenStore, AuthService authService,
            JwtService jwtService, RateLimitService rateLimitService,
            PlatformTransactionManager transactionManager) {
        this.deletionMapper = deletionMapper;
        this.userMapper = userMapper;
        this.purgeService = purgeService;
        this.tokenStore = tokenStore;
        this.authService = authService;
        this.jwtService = jwtService;
        this.rateLimitService = rateLimitService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public DeletionStatusVO status() {
        long userId = RequestContext.requireUserId();
        DeletionRequestEntity latest = deletionMapper.findLatest(userId);
        if (latest == null || !"COOLING".equals(latest.status)) {
            UserEntity user = userMapper.findById(userId);
            return new DeletionStatusVO(user == null ? "DELETED" : user.status, null, null, false);
        }
        return new DeletionStatusVO("PENDING_DELETE", UserTime.toOffset(latest.createdAt),
                UserTime.toOffset(latest.purgeAt), true);
    }

    /** 注销前二次认证：重新用微信 code 换 openid，确认与当前账号一致后发短时令牌。 */
    public DeletionStepUpVO stepUp(DeletionStepUpRequest request) {
        long userId = RequestContext.requireUserId();
        rateLimitService.checkUserStrict("account:delete-stepup", userId, 5, Duration.ofMinutes(10));
        UserEntity user = userMapper.findById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        String openid = authService.resolveOpenid(request.code());
        if (user.openid == null || !user.openid.equals(openid)) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "微信身份校验失败，请重新登录后再试");
        }
        JwtService.DeletionToken token = jwtService.issueDeletionToken(userId);
        return new DeletionStepUpVO(token.token(), token.expiresIn());
    }

    public DeletionStatusVO request(DeleteAccountRequest request) {
        long userId = RequestContext.requireUserId();
        if (!CONFIRM_TEXT.equals(request.confirmText().trim())) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请输入「确认注销」");
        }
        if (jwtService.parseDeletionToken(request.stepUpToken()) != userId) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "注销确认已失效，请重新验证微信身份");
        }
        if (userMapper.findById(userId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        String reason = request.reason() == null || request.reason().isBlank() ? null : request.reason().trim();
        // 先关闭历史冷静期工单并写入一张已到期的清理工单，三步在同一事务内完成。
        transactionTemplate.executeWithoutResult(status -> {
            deletionMapper.cancelOpen(userId, now);
            deletionMapper.insertImmediate(userId, reason, now);
            userMapper.updateDeletion(userId, "PENDING_DELETE", now);
        });

        try {
            // 复用 purge_user：业务数据物理删除，导出记录与工单脱敏保留。
            purgeService.purgeUser(userId);
        } catch (Exception ex) {
            log.error("immediate purge user {} failed", userId, ex);
            // 清理失败时把账号恢复为 ACTIVE，允许用户重试；避免留下可登录的 PENDING_DELETE 状态。
            try {
                transactionTemplate.executeWithoutResult(status -> {
                    deletionMapper.cancelOpen(userId, now);
                    userMapper.updateDeletion(userId, "ACTIVE", null);
                });
            } catch (Exception resetEx) {
                log.error("reset deletion state for user {} failed", userId, resetEx);
            }
            throw new BizException(ErrorCode.INTERNAL_ERROR, "账号删除失败，请稍后重试");
        }

        try {
            tokenStore.revokeAllForUser(userId);
        } catch (Exception ex) {
            // 删除已完成，令牌撤销失败不能让接口报错；拦截器仍会拒绝已删除用户。
            log.warn("revoke tokens for deleted user {} failed: {}", userId, ex.getMessage());
        }
        return new DeletionStatusVO("DELETED", null, null, false);
    }

    @Transactional
    public DeletionStatusVO cancel() {
        long userId = RequestContext.requireUserId();
        DeletionRequestEntity latest = deletionMapper.findLatest(userId);
        if (latest == null || !"COOLING".equals(latest.status)) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "当前没有可撤销的注销申请");
        }
        if (latest.purgeAt != null && !latest.purgeAt.isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "冷静期已结束，无法撤销");
        }
        deletionMapper.cancel(latest.id, LocalDateTime.now(ZoneOffset.UTC));
        String restoreStatus = "DISABLED".equals(latest.previousUserStatus) ? "DISABLED" : "ACTIVE";
        if (userMapper.restoreFromDeletion(userId, latest.purgeAt, restoreStatus) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "账号状态已变化，取消失败，请刷新后重试");
        }
        return status();
    }

}
