package com.offerdesk.module.admin.auth.service;

import com.offerdesk.module.admin.auth.domain.vo.AdminCaptchaVO;

public interface AdminCaptchaService {

    AdminCaptchaVO issue();
    boolean verify(String captchaId, String code);
}
