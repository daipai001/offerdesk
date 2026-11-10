package com.offerdesk.module.user.capability.service;

import com.offerdesk.module.user.capability.domain.vo.UserCapabilityProfileVO;

public interface UserCapabilityProfileService {

    UserCapabilityProfileVO profile();
    UserCapabilityProfileVO profile(long userId);
    UserCapabilityProfileVO override(String capabilityCode, String action, String note);
}
