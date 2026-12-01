package com.offerdesk.module.user.account.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.mapper.UserMapper;
import org.springframework.stereotype.Service;

/**
 * 账号写屏障。
 *
 * <p>注销是物理删除，已经通过认证的长任务（AI 解析、报告解读、简历优化、导出）
 * 仍可能在用户行删除后才走到写库。所有这类写操作在落库前必须重新确认账号仍存在，
 * 且对普通业务写入要求 ACTIVE；导出属于数据权利，只要求用户行仍存在。</p>
 */
@Service
public class AccountWriteGuard {

    private final UserMapper userMapper;

    public AccountWriteGuard(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    /** 用户行存在即可写：用于注销冷静期仍需生成的数据导出。 */
    public boolean exists(long userId) {
        return userMapper.findById(userId) != null;
    }

    /** 普通业务写入必须仍是 ACTIVE，PENDING_DELETE / DISABLED 一律拒绝。 */
    public boolean writable(long userId) {
        UserEntity user = userMapper.findById(userId);
        return user != null && "ACTIVE".equals(user.status);
    }

    public void requireExists(long userId) {
        if (!exists(userId)) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号已注销或不存在");
        }
    }

    public void requireWritable(long userId) {
        if (!writable(userId)) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号正在注销或已被禁用，不能继续写入");
        }
    }
}
