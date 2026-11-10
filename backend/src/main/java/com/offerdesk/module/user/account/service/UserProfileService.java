package com.offerdesk.module.user.account.service;

import com.offerdesk.module.user.account.domain.dto.UserProfileUpdateRequest;
import com.offerdesk.module.user.account.domain.vo.UserProfileVO;

public interface UserProfileService {

    UserProfileVO get();
    UserProfileVO update(UserProfileUpdateRequest request);
}
