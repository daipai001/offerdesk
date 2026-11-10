package com.offerdesk.module.user.account.service;

import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.mapper.UserMapper;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * 解析前脱敏：按用户设置把手机号、邮箱、身份证号和显式姓名替换为占位符。
 * 岗位 JD 与简历文本在进入规则解析前都会经过这里。
 */
@Service
public class DesensitizeService {

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern ID_CARD = Pattern.compile("(?<!\\d)\\d{17}[\\dXx](?!\\d)");
    private static final Pattern NAME_LABEL = Pattern.compile("(姓名|名字)\\s*[:：]\\s*[\\u4e00-\\u9fa5]{2,4}");

    private final UserMapper userMapper;

    public DesensitizeService(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    /** 用户开启脱敏时返回脱敏文本，否则原样返回。 */
    public String maskForUser(long userId, String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        UserEntity user = userMapper.findById(userId);
        if (user == null || !Boolean.TRUE.equals(user.desensitizeBeforeParse)) {
            return text;
        }
        return mask(text);
    }

    /** 纯文本脱敏，便于单测或内部复用。 */
    public String mask(String text) {
        String masked = EMAIL.matcher(text).replaceAll("[邮箱已脱敏]");
        masked = PHONE.matcher(masked).replaceAll("[手机号已脱敏]");
        masked = ID_CARD.matcher(masked).replaceAll("[身份证已脱敏]");
        masked = NAME_LABEL.matcher(masked).replaceAll("$1：[姓名已脱敏]");
        return masked;
    }
}
