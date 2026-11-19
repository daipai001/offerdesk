package com.offerdesk.module.user.account.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.account.domain.dto.DeleteAccountRequest;
import com.offerdesk.module.user.account.domain.dto.DeletionStepUpRequest;
import com.offerdesk.module.user.account.domain.dto.ProfileUpdateRequest;
import com.offerdesk.module.user.account.domain.dto.PrivacyUpdateRequest;
import com.offerdesk.module.user.task.domain.dto.ReminderSettingsUpdateRequest;
import com.offerdesk.module.user.account.domain.entity.ConsentEntity;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.application.mapper.ApplicationMapper;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.account.service.AccountService;
import com.offerdesk.module.user.storage.support.AvatarStorage;
import com.offerdesk.module.user.task.service.ReminderService;
import com.offerdesk.module.user.account.domain.vo.DeletionStatusVO;
import com.offerdesk.module.user.account.domain.vo.DeletionStepUpVO;
import com.offerdesk.module.user.account.domain.vo.MeResponse;
import com.offerdesk.module.user.task.domain.vo.ReminderSettingsVO;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.offerdesk.common.util.UserTime;
/**
 * 当前用户接口：资料、头像、通知状态与统计。
 */
@RestController
@RequestMapping("/api/v1/me")
@SecurityRequirement(name = "bearerAuth")
public class MeController {

    private static final int NICKNAME_MAX_LENGTH = 32;

    private final UserMapper userMapper;
    private final ResumeMapper resumeMapper;
    private final ApplicationMapper applicationMapper;
    private final AvatarStorage avatarStorage;
    private final ReminderService reminderService;
    private final AccountService accountService;

    public MeController(UserMapper userMapper, ResumeMapper resumeMapper, ApplicationMapper applicationMapper,
            AvatarStorage avatarStorage, ReminderService reminderService, AccountService accountService) {
        this.userMapper = userMapper;
        this.resumeMapper = resumeMapper;
        this.applicationMapper = applicationMapper;
        this.avatarStorage = avatarStorage;
        this.reminderService = reminderService;
        this.accountService = accountService;
    }

    @GetMapping
    public ApiResponse<MeResponse> me() {
        return ApiResponse.ok(buildMe(RequestContext.requireUserId()));
    }

    /**
     * 提醒规则读取与保存。
     */
    @GetMapping("/reminder-settings")
    public ApiResponse<ReminderSettingsVO> reminderSettings() {
        return ApiResponse.ok(reminderService.get());
    }

    @PatchMapping("/reminder-settings")
    public ApiResponse<ReminderSettingsVO> updateReminderSettings(
            @Valid @RequestBody ReminderSettingsUpdateRequest request) {
        return ApiResponse.ok(reminderService.update(request));
    }

    @GetMapping("/deletion")
    public ApiResponse<DeletionStatusVO> deletionStatus() {
        return ApiResponse.ok(accountService.status());
    }

    /** 隐私设置：解析前脱敏与外部 AI 授权。 */
    @PatchMapping("/privacy")
    @Transactional
    public ApiResponse<MeResponse> updatePrivacy(@Valid @RequestBody PrivacyUpdateRequest request) {
        long userId = RequestContext.requireUserId();
        if (request.desensitizeBeforeParse() == null && request.aiConsent() == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "至少修改一个隐私设置");
        }
        if (request.desensitizeBeforeParse() != null
                && userMapper.updateDesensitize(userId, request.desensitizeBeforeParse()) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (request.aiConsent() != null
                && userMapper.updateAiConsent(userId, request.aiConsent()) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return ApiResponse.ok(buildMe(userId));
    }

    /** 注销账号：确认后立即物理删除，不保留冷静期。 */
    /** 注销前二次认证：用新的微信 code 换 5 分钟有效的删除令牌。 */
    @PostMapping("/deletion/step-up")
    public ApiResponse<DeletionStepUpVO> deletionStepUp(@Valid @RequestBody DeletionStepUpRequest request) {
        return ApiResponse.ok(accountService.stepUp(request));
    }

    @DeleteMapping
    public ApiResponse<DeletionStatusVO> deleteAccount(@Valid @RequestBody DeleteAccountRequest request) {
        return ApiResponse.ok(accountService.request(request));
    }

    @PostMapping("/deletion/cancel")
    public ApiResponse<DeletionStatusVO> cancelDeletion() {
        return ApiResponse.ok(accountService.cancel());
    }

    /**
     * 完善资料：昵称必填，城市可选；城市用于匹配报告的城市硬门槛。
     */
    @PatchMapping("/profile")
    @Transactional
    public ApiResponse<MeResponse> updateProfile(@Valid @RequestBody ProfileUpdateRequest request) {
        long userId = RequestContext.requireUserId();
        UserEntity user = userMapper.findById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        String nickname = request.nickname().trim();
        if (nickname.isEmpty() || nickname.length() > NICKNAME_MAX_LENGTH) {
            throw new BizException(ErrorCode.INVALID_PARAM, "昵称需为 1-32 个字符");
        }
        // city 为 null 表示不修改，空字符串表示清空；避免微信授权登录覆盖已有城市。
        String city = request.city() == null ? user.city
                : request.city().isBlank() ? null : request.city().trim();
        String avatarUrl = request.avatarUrl() == null ? "" : request.avatarUrl().trim();
        if (!avatarUrl.isEmpty()) {
            if (!avatarUrl.startsWith("https://") && !avatarUrl.startsWith("http://")) {
                throw new BizException(ErrorCode.INVALID_PARAM, "头像地址必须是 http/https URL");
            }
            userMapper.updateAvatar(userId, avatarUrl);
        }
        if (userMapper.updateProfile(userId, nickname, city) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return ApiResponse.ok(buildMe(userId));
    }

    /**
     * 头像由 button open-type="chooseAvatar" 选择后上传，文件落本地，库里只存相对路径。
     */
    @PostMapping("/avatar")
    @Transactional
    public ApiResponse<MeResponse> updateAvatar(@RequestParam("file") MultipartFile file) {
        long userId = RequestContext.requireUserId();
        UserEntity user = userMapper.findById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }

        String avatarUrl = avatarStorage.save(userId, file);
        if (userMapper.updateAvatar(userId, avatarUrl) == 0) {
            avatarStorage.delete(avatarUrl);
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        avatarStorage.delete(user.avatarUrl);
        return ApiResponse.ok(buildMe(userId));
    }

    private MeResponse buildMe(long userId) {
        UserEntity user = userMapper.findById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }

        ConsentEntity consent = userMapper.findWechatConsent(userId);
        String wechatStatus = consent == null ? "NOT_AUTHORIZED" : consent.status;
        int quotaLeft = consent != null && "GRANTED".equals(consent.status) && consent.quota != null ? consent.quota : 0;

        LocalDateTime endOfDayUtc = LocalDate.now(UserTime.ZONE).plusDays(1)
                .atStartOfDay(UserTime.ZONE)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();

        MeResponse.Counts counts = new MeResponse.Counts(
                userMapper.countJobs(userId),
                userMapper.countApplications(userId),
                applicationMapper.countActive(userId),
                userMapper.countTasksDue(userId, endOfDayUtc),
                resumeMapper.countItems(userId));

        return new MeResponse(
                Long.toString(user.id),
                user.nickname == null ? "" : user.nickname,
                user.avatarUrl,
                user.city,
                Boolean.TRUE.equals(user.desensitizeBeforeParse),
                Boolean.TRUE.equals(user.aiConsent),
                user.agreementVersion,
                new MeResponse.Notice(wechatStatus, quotaLeft),
                counts);
    }
}
