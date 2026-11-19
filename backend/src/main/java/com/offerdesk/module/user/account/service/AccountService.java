package com.offerdesk.module.user.account.service;

import com.offerdesk.module.user.account.domain.dto.DeleteAccountRequest;
import com.offerdesk.module.user.account.domain.dto.DeletionStepUpRequest;
import com.offerdesk.module.user.account.domain.vo.DeletionStatusVO;
import com.offerdesk.module.user.account.domain.vo.DeletionStepUpVO;

public interface AccountService {

    DeletionStatusVO status();
    DeletionStepUpVO stepUp(DeletionStepUpRequest request);
    DeletionStatusVO request(DeleteAccountRequest request);
    DeletionStatusVO cancel();
}
