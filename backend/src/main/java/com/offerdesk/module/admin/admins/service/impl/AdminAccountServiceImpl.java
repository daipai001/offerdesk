package com.offerdesk.module.admin.admins.service.impl;

import com.offerdesk.module.admin.admins.service.AdminAccountService;

import com.offerdesk.module.admin.admins.domain.dto.AdminCreateRequest;
import com.offerdesk.module.admin.admins.domain.dto.AdminUpdateRequest;
import com.offerdesk.module.admin.admins.domain.entity.AdminAccountRowEntity;
import com.offerdesk.module.admin.admins.domain.entity.AdminUserEntity;
import com.offerdesk.module.admin.admins.mapper.AdminAccountMapper;
import com.offerdesk.module.admin.admins.mapper.AdminUserMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.admins.domain.vo.AdminUserListVO;
import com.offerdesk.module.admin.admins.domain.vo.AdminUserVO;
import com.offerdesk.module.admin.admins.domain.vo.RoleListVO;
import com.offerdesk.module.admin.admins.domain.vo.RoleVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.service.AdminSessionService;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理员账号写接口：创建、修改、重置口令、软删除，以及角色选项。
 *
 * <p>安全护栏（见 docs/planned/spec/rule-snapshot-and-admin-write.md §B3）：
 * <ol>
 *   <li>不能禁用或删除自己，否则会把自己锁在门外；</li>
 *   <li>不能修改自己的角色，避免自提权；显示名可以改；</li>
 *   <li>系统始终保留至少 1 个 ACTIVE 的 OPS_ADMIN；</li>
 *   <li>口令只存 BCrypt 哈希，永不回显、不写日志、不进审计；</li>
 *   <li>所有写操作与审计同事务，审计失败则业务不落地。</li>
 * </ol>
 */
@Service
public class AdminAccountServiceImpl implements AdminAccountService {

    /** 角色码只允许这三个，多角色取并集权限。 */
    private static final Set<String> ROLE_CODES = Set.of("OPS_ADMIN", "OPS_VIEWER", "SECURITY_AUDITOR");
    private static final Set<String> STATUSES = Set.of("ACTIVE", "DISABLED");
    private static final String OPS_ADMIN = "OPS_ADMIN";
    private static final int MIN_PASSWORD_LENGTH = 12;
    private static final int MAX_PASSWORD_LENGTH = 72;
    private static final int MAX_DISPLAY_NAME_LENGTH = 64;
    /** 只做形状校验；真正的身份由登录链路保证。 */
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private final AdminAccountMapper adminAccountMapper;
    /** 读单个账号与角色码复用登录链路的 Mapper，避免两套读口径。 */
    private final AdminUserMapper adminUserMapper;
    private final AdminSessionService adminSessionService;
    private final AdminAuditService adminAuditService;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public AdminAccountServiceImpl(AdminAccountMapper adminAccountMapper, AdminUserMapper adminUserMapper,
            AdminSessionService adminSessionService, AdminAuditService adminAuditService) {
        this.adminAccountMapper = adminAccountMapper;
        this.adminUserMapper = adminUserMapper;
        this.adminSessionService = adminSessionService;
        this.adminAuditService = adminAuditService;
    }

    /** 管理员与角色列表（admin.read），归属管理员模块而不是系统设置模块。 */
    public AdminUserListVO list() {
        return new AdminUserListVO(adminAccountMapper.listRows().stream().map(AdminUserVO::of).toList());
    }

    /** 角色选项（admin.read），供前端角色多选下拉。 */
    public RoleListVO roles() {
        return new RoleListVO(adminAccountMapper.listRoles().stream().map(RoleVO::of).toList());
    }

    /** 创建管理员：邮箱全局唯一（含已软删除），创建后不可修改。 */
    @Transactional
    public AdminUserVO create(AdminCreateRequest request, String ip) {
        AdminContext.requirePermission(AdminPermissions.ADMIN_MANAGE);
        String email = normalizeEmail(request.email());
        String displayName = requireText(request.displayName(), MAX_DISPLAY_NAME_LENGTH, "display_name");
        List<String> roles = validateRoles(request.roles());
        String status = validateStatus(request.status(), "ACTIVE");
        validatePassword(request.password(), email, displayName);
        if (adminAccountMapper.findIdByEmail(email) != null) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "该邮箱已被使用：" + email);
        }

        AdminUserEntity user = new AdminUserEntity();
        user.email = email;
        user.passwordHash = passwordEncoder.encode(request.password());
        user.displayName = displayName;
        user.status = status;
        try {
            adminAccountMapper.insert(user);
        } catch (DuplicateKeyException ex) {
            // 并发下唯一键兜底
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "该邮箱已被使用：" + email);
        }
        replaceRoles(user.id, roles);

        adminAuditService.log(null, "ADMIN_CREATE", "ADMIN", user.id, "SUCCESS",
                Map.of("email", email, "roles", roles), ip);
        return vo(user.id);
    }

    /** 修改显示名 / 角色 / 状态（局部更新）。 */
    @Transactional
    public AdminUserVO update(long id, AdminUpdateRequest request, String ip) {
        AdminContext.requirePermission(AdminPermissions.ADMIN_MANAGE);
        // 先把当前 OPS_ADMIN 集合锁住，下面的“至少保留一个”检查才不会被并发绕过。
        adminAccountMapper.lockActiveOpsAdmins();
        AdminUserEntity target = requireAdmin(id);
        long operatorId = AdminContext.requireAdminId();
        List<String> currentRoles = adminUserMapper.findRoleCodes(id);

        List<String> changedFields = new ArrayList<>();
        String displayName = target.displayName;
        if (request.displayName() != null) {
            displayName = requireText(request.displayName(), MAX_DISPLAY_NAME_LENGTH, "display_name");
            if (!displayName.equals(target.displayName)) {
                changedFields.add("display_name");
            }
        }
        String status = target.status;
        boolean statusChanged = false;
        if (request.status() != null) {
            // 空白状态视为“不修改”，避免 validateStatus 返回 null 后 NPE。
            status = validateStatus(request.status(), target.status);
            statusChanged = !status.equals(target.status);
            if (statusChanged) {
                changedFields.add("status");
            } else {
                status = target.status;
            }
        }
        List<String> roles = currentRoles;
        boolean roleChange = false;
        if (request.roles() != null) {
            roles = validateRoles(request.roles());
            roleChange = !new HashSet<>(roles).equals(new HashSet<>(currentRoles));
            if (roleChange) {
                changedFields.add("roles");
            }
        }

        // 护栏 2：不能修改自己的角色（显示名可以改）
        if (id == operatorId && roleChange) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "不能修改自己的角色");
        }
        boolean disabling = "DISABLED".equals(status) && !"DISABLED".equals(target.status);
        // 护栏 1：不能禁用自己
        if (id == operatorId && disabling) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "不能禁用自己");
        }
        // 护栏 3：系统必须保留至少 1 个 ACTIVE 的 OPS_ADMIN
        boolean losingOpsAdmin = currentRoles.contains(OPS_ADMIN) && "ACTIVE".equals(target.status)
                && (!roles.contains(OPS_ADMIN) || "DISABLED".equals(status));
        if (losingOpsAdmin && adminAccountMapper.countOtherActiveOpsAdmins(id) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                    "系统必须保留至少一个 ACTIVE 的 OPS_ADMIN，请先新增或启用其他运营管理员");
        }

        if (changedFields.isEmpty()) {
            // 没有任何改动：幂等返回，不写库也不记审计
            return vo(id);
        }

        boolean profileChanged = changedFields.stream()
                .anyMatch(field -> !"roles".equals(field));
        adminAccountMapper.updateProfile(id, displayName, status);
        if (roleChange) {
            replaceRoles(id, roles);
        }
        if (statusChanged && "DISABLED".equals(status)) {
            // 禁用立即生效：吊销该管理员全部会话，已签发的 access 令牌下一次请求即失效
            adminSessionService.revokeAll(id);
        }

        if (profileChanged) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("fields", changedFields.stream().filter(field -> !"roles".equals(field)).toList());
            if (statusChanged) {
                meta.put("status", Map.of("from", target.status, "to", status));
            }
            adminAuditService.log(null, "ADMIN_UPDATE", "ADMIN", id, "SUCCESS", meta, ip);
        }
        if (roleChange) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("from", currentRoles);
            meta.put("to", roles);
            adminAuditService.log(null, "ADMIN_ROLE_CHANGE", "ADMIN", id, "SUCCESS", meta, ip);
        }
        return vo(id);
    }

    /** 重置口令：清空失败计数与锁定，并吊销该账号全部会话（旧令牌立即失效）。 */
    @Transactional
    public AdminUserVO resetPassword(long id, String password, String ip) {
        AdminContext.requirePermission(AdminPermissions.ADMIN_MANAGE);
        AdminUserEntity target = requireAdmin(id);
        validatePassword(password, target.email, target.displayName);
        adminAccountMapper.resetPassword(id, passwordEncoder.encode(password));
        adminSessionService.revokeAll(id);
        adminAuditService.log(null, "ADMIN_PASSWORD_RESET", "ADMIN", id, "SUCCESS",
                Map.of("self", id == AdminContext.requireAdminId()), ip);
        return vo(id);
    }

    /**
     * 重置 MFA：丢手机或密钥轮换后的兜底手段。
     *
     * <p>只能由其他管理员操作（自己重置自己等于绕过第二因素，请在「账号安全」里用口令关闭）；
     * 重置后清空密钥并吊销目标全部会话，下次登录回到单口令流程，可重新绑定。
     */
    @Transactional
    public AdminUserVO resetMfa(long id, String ip) {
        AdminContext.requirePermission(AdminPermissions.ADMIN_MANAGE);
        AdminUserEntity target = requireAdmin(id);
        if (id == AdminContext.requireAdminId()) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                    "不能重置自己的 MFA，请在账号安全中用口令关闭");
        }
        if (!Boolean.TRUE.equals(target.mfaEnabled)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "该管理员未开启 MFA");
        }
        adminUserMapper.updateMfa(id, false, null);
        adminSessionService.revokeAll(id);
        // meta 只记邮箱，绝不写密钥或动态码
        adminAuditService.log(null, "ADMIN_MFA_RESET", "ADMIN", id, "SUCCESS",
                Map.of("email", target.email), ip);
        return vo(id);
    }

    /** 软删除：deleted_at + DISABLED，行保留，历史审计仍可追溯。 */
    @Transactional
    public AdminUserVO delete(long id, String ip) {
        AdminContext.requirePermission(AdminPermissions.ADMIN_MANAGE);
        adminAccountMapper.lockActiveOpsAdmins();
        AdminUserEntity target = requireAdmin(id);
        if (id == AdminContext.requireAdminId()) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "不能删除自己");
        }
        List<String> roles = adminUserMapper.findRoleCodes(id);
        boolean removingOpsAdmin = roles.contains(OPS_ADMIN) && "ACTIVE".equals(target.status);
        if (removingOpsAdmin && adminAccountMapper.countOtherActiveOpsAdmins(id) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                    "系统必须保留至少一个 ACTIVE 的 OPS_ADMIN，请先新增或启用其他运营管理员");
        }
        adminAccountMapper.softDelete(id, LocalDateTime.now(ZoneOffset.UTC));
        adminSessionService.revokeAll(id);
        adminAuditService.log(null, "ADMIN_DELETE", "ADMIN", id, "SUCCESS",
                Map.of("email", target.email, "roles", roles), ip);
        return vo(id);
    }

    // ------------------------------------------------------------------

    private AdminUserVO vo(long id) {
        AdminAccountRowEntity row = adminAccountMapper.findRowById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return AdminUserVO.of(row);
    }

    private AdminUserEntity requireAdmin(long id) {
        AdminUserEntity admin = adminUserMapper.findById(id);
        if (admin == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "管理员账号不存在");
        }
        return admin;
    }

    private void replaceRoles(long adminId, List<String> roles) {
        adminAccountMapper.deleteRoles(adminId);
        for (String role : roles) {
            if (adminAccountMapper.insertRole(adminId, role) == 0) {
                throw new BizException(ErrorCode.INVALID_PARAM, "未知角色：" + role);
            }
        }
    }

    private static String normalizeEmail(String email) {
        String value = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
        if (value == null || !EMAIL_PATTERN.matcher(value).matches()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "email 格式不正确");
        }
        return value;
    }

    private static String requireText(String value, int maxLength, String field) {
        String text = value == null ? null : value.trim();
        if (text == null || text.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, field + " 不能为空");
        }
        if (text.length() > maxLength) {
            throw new BizException(ErrorCode.INVALID_PARAM, field + " 最长 " + maxLength + " 字");
        }
        return text;
    }

    private static String validateStatus(String status, String defaultStatus) {
        if (status == null || status.isBlank()) {
            if (defaultStatus == null) {
                return null;
            }
            return defaultStatus;
        }
        String value = status.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(value)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "status 只支持 ACTIVE 或 DISABLED");
        }
        return value;
    }

    private static List<String> validateRoles(List<String> roles) {
        if (roles == null || roles.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "roles 至少 1 个");
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String role : roles) {
            String code = role == null ? null : role.trim().toUpperCase(Locale.ROOT);
            if (code == null || !ROLE_CODES.contains(code)) {
                throw new BizException(ErrorCode.INVALID_PARAM,
                        "roles 只支持 OPS_ADMIN / OPS_VIEWER / SECURITY_AUDITOR");
            }
            unique.add(code);
        }
        return List.copyOf(unique);
    }

    /**
     * 口令规则：12..72 字符；大写/小写/数字/符号至少 3 类；
     * 不含首尾空白；不得等于邮箱或显示名。错误信息不回显口令。
     */
    private static void validatePassword(String password, String email, String displayName) {
        if (password == null
                || password.length() < MIN_PASSWORD_LENGTH || password.length() > MAX_PASSWORD_LENGTH) {
            throw new BizException(ErrorCode.INVALID_PARAM,
                    "password 长度必须在 " + MIN_PASSWORD_LENGTH + " 到 " + MAX_PASSWORD_LENGTH + " 之间");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            // BCrypt 只处理前 72 字节；中文密码必须按 UTF-8 字节数限制，否则会被静默截断。
            throw new BizException(ErrorCode.INVALID_PARAM, "password UTF-8 长度不能超过 72 字节");
        }
        if (!password.equals(password.strip())) {
            throw new BizException(ErrorCode.INVALID_PARAM, "password 首尾不能有空白字符");
        }
        int classes = 0;
        if (password.chars().anyMatch(Character::isUpperCase)) {
            classes++;
        }
        if (password.chars().anyMatch(Character::isLowerCase)) {
            classes++;
        }
        if (password.chars().anyMatch(Character::isDigit)) {
            classes++;
        }
        if (password.chars().anyMatch(code -> !Character.isLetterOrDigit(code))) {
            classes++;
        }
        if (classes < 3) {
            throw new BizException(ErrorCode.INVALID_PARAM,
                    "password 需包含大写字母 / 小写字母 / 数字 / 符号中的至少 3 类");
        }
        if (password.equalsIgnoreCase(email) || password.equalsIgnoreCase(displayName)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "password 不能与邮箱或显示名相同");
        }
    }
}
